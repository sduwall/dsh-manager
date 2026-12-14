package com.dsh.manager.service.recipe;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.RecipeRequest;
import com.dsh.manager.domain.entity.ProfileAsset;
import com.dsh.manager.domain.entity.Recipe;
import com.dsh.manager.domain.entity.RecipeGrant;
import com.dsh.manager.domain.vo.RecipeOptionsVO;
import com.dsh.manager.domain.vo.RecipeVO;
import com.dsh.manager.exception.AccessDeniedException;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.repository.RecipeGrantMapper;
import com.dsh.manager.repository.RecipeMapper;
import com.dsh.manager.repository.RoleMapper;
import com.dsh.manager.repository.UserMapper;
import com.dsh.manager.service.asset.CapabilityCatalogLookup;
import com.dsh.manager.service.asset.ProfileAssetService;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 配方广场目录服务。
 *
 * <p>读侧分两路：{@link #listPublished(OidcPrincipal)} 供客户端拉取（仅上架 <b>且当前身份可使用</b>），
 * {@link #listForConsole(OidcPrincipal)} 供管控端维护（全状态，按授权过滤，带 canManage / canUse）。
 * 写侧要求对该配方有管理权：全局 {@code recipe:manage} / ADMIN 角色、该配方的 MANAGE 授权行，
 * 或「profile 继承」——对该配方建议 profile 下任一工作台有管理权。
 *
 * <p>授权存 {@code tbl_recipe_grant}（一条授权一行），profile 维度的权限由
 * {@link ProfileAccessResolver} 从工作台授权折算，因此管理员给一个工作台授权后，
 * 该 profile 的配方随之可用、可维护，不需要逐条补授权。
 * 继承是单向的：配方授权不会反过来让人获得该 profile 下工作台的权限。
 *
 * <p>包清单存 {@code tbl_profile_asset}（owner_type=RECIPE）一包一行，
 * 不再写 {@code bundles_json}：几百个包也只是一批小行，且能按能力码反查被哪些配方引用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecipeService {

    private static final int STATUS_PUBLISHED = 1;
    private static final int MAX_USER_OPTIONS = 500;

    private final RecipeMapper recipeMapper;
    private final AccessGuard accessGuard;
    private final ProfileAssetService profileAssetService;
    private final CapabilityCatalogLookup catalogLookup;
    private final RecipeGrantMapper recipeGrantMapper;
    private final ProfileAccessResolver profileAccessResolver;
    private final RoleMapper roleMapper;
    private final UserMapper userMapper;

    // ===================== 读：客户端 =====================

    /** 客户端拉取（旧签名，保留既有单测语义）：仅上架项，不做授权过滤。 */
    public List<RecipeVO> listPublished() {
        return toVOs(selectPublished());
    }

    /** 客户端拉取：仅上架且当前身份有使用权限，按 sort_order 升序。 */
    public List<RecipeVO> listPublished(OidcPrincipal principal) {
        return enrich(selectPublished(), principal, false);
    }

    // ===================== 读：管控端 =====================

    /** 管控端列表（旧签名，保留既有单测语义）：全状态，要求全局管理权限。 */
    public List<RecipeVO> listAll() {
        accessGuard.requireConsole(Permission.RECIPE_MANAGE);
        return toVOs(selectAll());
    }

    /**
     * 管控端列表：按配方授权过滤，并回传 canManage / canUse 与四组授权主体供 UI 控制。
     *
     * <p>只校验「来自管控端」，不再要求全局 {@code recipe:manage}：否则拿到配方级管理授权的人
     * 连页面都打不开。可见范围由 {@link RecipeAcl} 决定，只有使用权的人进页面是只读。
     */
    public List<RecipeVO> listForConsole(OidcPrincipal principal) {
        requireConsoleClient(principal);
        return enrich(selectAll(), principal, true);
    }

    /** 授权编辑器候选：与配方相关的角色 + 全局用户。 */
    public RecipeOptionsVO options(OidcPrincipal principal) {
        requireConsoleClient(principal);
        RecipeOptionsVO options = new RecipeOptionsVO();
        Set<String> relatedRoles = recipeRelatedRoleCodes();
        List<com.dsh.manager.domain.vo.RoleVO> roles = roleMapper.listRoles();
        if (roles != null) {
            options.setRoles(roles.stream()
                    .filter(role -> role != null && relatedRoles.contains(role.getRoleCode()))
                    .map(role -> {
                        RecipeOptionsVO.RoleOption option = new RecipeOptionsVO.RoleOption();
                        option.setRoleCode(role.getRoleCode());
                        option.setRoleName(role.getRoleName());
                        return option;
                    }).collect(Collectors.toList()));
        }
        // 配方用户选择器不按授权状态过滤（all），保持与历史行为一致。
        List<com.dsh.manager.domain.vo.UserVO> users = userMapper.selectPage("", "", -1, "all", 0, MAX_USER_OPTIONS);
        if (users != null) {
            options.setUsers(users.stream().map(u -> {
                RecipeOptionsVO.UserOption option = new RecipeOptionsVO.UserOption();
                option.setSub(u.getSub());
                option.setUsername(u.getUsername());
                option.setDisplayName(u.getDisplayName());
                return option;
            }).filter(u -> StringUtils.hasText(u.getSub())).collect(Collectors.toList()));
        }
        return options;
    }

    // ===================== 写 =====================

    /** 新增或编辑（旧签名，保留既有单测语义）。 */
    @Transactional(rollbackFor = Exception.class)
    public RecipeVO save(RecipeRequest req) {
        return saveInternal(req, legacyPrincipal(accessGuard.requireConsole(Permission.RECIPE_MANAGE)));
    }

    /** 新增或编辑：按目标配方 / profile 授权判定管理权；授权行与引用行同事务重建。 */
    @Transactional(rollbackFor = Exception.class)
    public RecipeVO save(RecipeRequest req, OidcPrincipal principal) {
        requireConsoleClient(principal);
        return saveInternal(req, principal);
    }

    /** 版本区间归一化：空 / {@code *} 存 {@code *}；非法表达式按参数错误拒绝（配置阶段就暴露问题）。 */
    private static String versionRangeOf(String raw) {
        String text = raw == null ? "" : raw.trim();
        try {
            return com.dsh.manager.common.DshVersionRange.parse(text).toString();
        } catch (RuntimeException e) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "dsh 版本区间不合法：" + text + "（" + e.getMessage() + "）");
        }
    }

    private RecipeVO saveInternal(RecipeRequest req, OidcPrincipal principal) {
        validate(req);
        Recipe existing = req.getId() == null ? null : recipeMapper.selectById(req.getId());
        if (req.getId() != null && existing == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "配方不存在: " + req.getId());
        }
        if (existing != null) {
            requireManageRecipe(existing, principal);
        } else if (!canCreateRecipe(principal)) {
            throw new AccessDeniedException("没有配方管理权限，无法新增");
        }

        Recipe entity = new Recipe();
        entity.setRecipeCode(req.getRecipeCode().trim());
        entity.setTitleZh(req.getTitleZh());
        entity.setTitleEn(req.getTitleEn());
        entity.setDescZh(req.getDescZh() == null ? "" : req.getDescZh());
        entity.setDescEn(req.getDescEn() == null ? "" : req.getDescEn());
        entity.setSuggestedProfile(req.getSuggestedProfile().trim());
        entity.setSortOrder(req.getSortOrder() == null ? 0 : req.getSortOrder());
        entity.setStatus(req.getStatus() == null ? STATUS_PUBLISHED : req.getStatus());
        // 版本区间：空 / * 统一存 *；非法表达式直接按参数错误拒绝，避免脏数据进库。
        entity.setDshVersionRange(versionRangeOf(req.getDshVersionRange()));
        entity.setUpdateTime(LocalDateTime.now());

        if (req.getId() != null) {
            // 唯一码不允许改成与别的配方冲突
            QueryWrapper<Recipe> dup = new QueryWrapper<>();
            dup.eq("recipe_code", entity.getRecipeCode()).ne("id", req.getId());
            if (recipeMapper.selectCount(dup) > 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "配方唯一码已存在: " + entity.getRecipeCode());
            }
            entity.setId(req.getId());
            recipeMapper.updateById(entity);
        } else {
            QueryWrapper<Recipe> dup = new QueryWrapper<>();
            dup.eq("recipe_code", entity.getRecipeCode());
            if (recipeMapper.selectCount(dup) > 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "配方唯一码已存在: " + entity.getRecipeCode());
            }
            entity.setCreateTime(LocalDateTime.now());
            recipeMapper.insert(entity);
        }
        // 插件、技能分开落引用行：能解析到目录的记 PICKED，解析不到的是手工规格（MANUAL）。
        // 主键以「查回来的实体」为准：MyBatis 回填与测试里的 mock 都可能有延迟，
        // 用 null 主键去写引用行 / 授权行会静默丢数据。
        Recipe saved = recipeMapper.selectById(entity.getId());
        Long savedId = saved != null && saved.getId() != null ? saved.getId() : entity.getId();
        List<ProfileAsset> assets = buildAssets(savedId, req);
        profileAssetService.replace(ProfileAsset.OWNER_RECIPE, savedId, assets);
        // 授权行随主体同事务重建：先删后插，改一个主体不整列覆盖。
        replaceGrants(savedId, req);

        RecipeVO vo = RecipeVO.from(saved == null ? entity : saved);
        vo.applyAssets(assets);
        vo.applyGrants(loadGrantsByRecipeId(savedId));
        applyPermissions(vo, principal);
        return vo;
    }

    /** 删除配方：引用行、授权行一并删除；要求对该配方有管理权。 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        deleteInternal(id, legacyPrincipal(accessGuard.requireConsole(Permission.RECIPE_MANAGE)));
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, OidcPrincipal principal) {
        requireConsoleClient(principal);
        deleteInternal(id, principal);
    }

    private void deleteInternal(Long id, OidcPrincipal principal) {
        if (id == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "配方 id 不能为空");
        }
        Recipe existing = recipeMapper.selectById(id);
        if (existing == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "配方不存在: " + id);
        }
        requireManageRecipe(existing, principal);
        profileAssetService.deleteByOwner(ProfileAsset.OWNER_RECIPE, id);
        recipeGrantMapper.delete(new QueryWrapper<RecipeGrant>().eq("recipe_id", id));
        recipeMapper.deleteById(id);
    }

    // ===================== 内部 =====================

    private List<Recipe> selectPublished() {
        QueryWrapper<Recipe> qw = new QueryWrapper<>();
        qw.eq("status", STATUS_PUBLISHED);
        qw.orderByAsc("sort_order").orderByAsc("id");
        return recipeMapper.selectList(qw);
    }

    private List<Recipe> selectAll() {
        QueryWrapper<Recipe> qw = new QueryWrapper<>();
        qw.orderByAsc("sort_order").orderByAsc("id");
        return recipeMapper.selectList(qw);
    }

    private void validate(RecipeRequest req) {
        if (req == null || !StringUtils.hasText(req.getRecipeCode())
                || !StringUtils.hasText(req.getTitleZh()) || !StringUtils.hasText(req.getTitleEn())
                || !StringUtils.hasText(req.getSuggestedProfile())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "配方唯一码、中英标题与建议 profile 均为必填");
        }
    }

    /**
     * 请求 → 引用行。
     *
     * <p>插件、技能各走各的目录解析：解析到目录的记 PICKED，解析不到的是手工规格（MANUAL）。
     */
    private List<ProfileAsset> buildAssets(Long recipeId, RecipeRequest req) {
        List<ProfileAsset> assets = new ArrayList<>();
        int order = appendTyped(assets, recipeId, ProfileAsset.CAP_PLUGIN, req.getPlugins(), 0);
        appendTyped(assets, recipeId, ProfileAsset.CAP_SKILL, req.getSkills(), order);
        return assets;
    }

    /** 同类型的一组规格按顺序追加；类型由调用方给定，解析也限定在对应目录。 */
    private int appendTyped(List<ProfileAsset> assets, Long recipeId, String capType,
                            List<String> specs, int startOrder) {
        if (specs == null || specs.isEmpty()) {
            return startOrder;
        }
        int order = startOrder;
        for (String raw : specs) {
            if (!StringUtils.hasText(raw)) {
                continue;
            }
            String spec = raw.trim();
            CapabilityCatalogLookup.Resolved resolved = catalogLookup.resolveSpec(capType, spec);
            assets.add(ProfileAsset.of(ProfileAsset.OWNER_RECIPE, recipeId, capType, spec,
                    resolved == null ? "" : resolved.capCode(),
                    resolved == null ? "" : resolved.entryId(),
                    resolved == null ? ProfileAsset.SOURCE_MANUAL : ProfileAsset.SOURCE_PICKED, order++));
        }
        return order;
    }

    /** 列表统一出口（旧语义）：只回填包清单，不判定授权。 */
    private List<RecipeVO> toVOs(List<Recipe> recipes) {
        if (recipes == null || recipes.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Long, List<ProfileAsset>> assets = profileAssetService.grouped(
                ProfileAsset.OWNER_RECIPE, recipeIds(recipes));
        return recipes.stream().map(r -> {
            RecipeVO vo = RecipeVO.from(r);
            vo.applyAssets(assets.get(r.getId()));
            return vo;
        }).collect(Collectors.toList());
    }

    /**
     * 列表统一出口（带授权）：一次批量取包清单 + 一次批量取授权行，再逐条判定 canManage / canUse。
     *
     * <p>{@code console=false} 时按「可使用」过滤（客户端只该看到能用的配方）；
     * {@code console=true} 时按「可管理或可使用」过滤，并回显四组授权主体供编辑。
     */
    private List<RecipeVO> enrich(List<Recipe> recipes, OidcPrincipal principal, boolean console) {
        if (recipes == null || recipes.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> ids = recipeIds(recipes);
        Map<Long, List<ProfileAsset>> assets = profileAssetService.grouped(ProfileAsset.OWNER_RECIPE, ids);
        // 授权行不论客户端还是管控端都要读：客户端靠它判定「显式授权」，管控端还要回显四组主体。
        Map<Long, List<RecipeGrant>> grants = groupByRecipe(loadGrants(ids));
        ProfileAccess access = resolve(principal);

        List<RecipeVO> result = new ArrayList<>();
        for (Recipe row : recipes) {
            RecipeVO vo = RecipeVO.from(row);
            vo.applyAssets(assets.get(row.getId()));
            List<RecipeGrant> rowGrants = grants.getOrDefault(row.getId(), Collections.emptyList());
            boolean canManage = RecipeAcl.canManage(principal, rowGrants, access, row.getSuggestedProfile());
            boolean canUse = RecipeAcl.canUse(principal, rowGrants, access, row.getSuggestedProfile());
            if (console) {
                vo.applyGrants(rowGrants);
                vo.setCanManage(canManage);
                vo.setCanUse(canUse);
                if (!canManage && !canUse) {
                    continue;
                }
            } else if (!canUse) {
                continue;
            }
            result.add(vo);
        }
        return result;
    }

    private void applyPermissions(RecipeVO vo, OidcPrincipal principal) {
        List<RecipeGrant> grants = loadGrantsByRecipeId(vo.getId());
        ProfileAccess access = resolve(principal);
        vo.setCanManage(RecipeAcl.canManage(principal, grants, access, vo.getSuggestedProfile()));
        vo.setCanUse(RecipeAcl.canUse(principal, grants, access, vo.getSuggestedProfile()));
    }

    private ProfileAccess resolve(OidcPrincipal principal) {
        if (principal == null) {
            return ProfileAccess.none();
        }
        ProfileAccess access = profileAccessResolver == null ? null : profileAccessResolver.resolve(principal);
        return access == null ? ProfileAccess.none() : access;
    }

    private static List<Long> recipeIds(Collection<Recipe> recipes) {
        return recipes.stream().map(Recipe::getId).filter(Objects::nonNull).distinct()
                .collect(Collectors.toList());
    }

    private List<RecipeGrant> loadGrants(List<Long> recipeIds) {
        if (recipeIds == null || recipeIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<RecipeGrant> grants = recipeGrantMapper.selectList(
                new QueryWrapper<RecipeGrant>().in("recipe_id", recipeIds));
        return grants == null ? Collections.emptyList() : grants;
    }

    private List<RecipeGrant> loadGrantsByRecipeId(Long recipeId) {
        if (recipeId == null) {
            return Collections.emptyList();
        }
        List<RecipeGrant> grants = recipeGrantMapper.selectList(
                new QueryWrapper<RecipeGrant>().eq("recipe_id", recipeId));
        return grants == null ? Collections.emptyList() : grants;
    }

    private static Map<Long, List<RecipeGrant>> groupByRecipe(List<RecipeGrant> grants) {
        if (grants == null || grants.isEmpty()) {
            return Collections.emptyMap();
        }
        return grants.stream().filter(g -> g != null && g.getRecipeId() != null)
                .collect(Collectors.groupingBy(RecipeGrant::getRecipeId));
    }

    /** 删除旧授权行后按请求重建四组主体（去重、去空白）。 */
    private void replaceGrants(Long recipeId, RecipeRequest req) {
        if (recipeId == null) {
            return;
        }
        recipeGrantMapper.delete(new QueryWrapper<RecipeGrant>().eq("recipe_id", recipeId));
        LocalDateTime now = LocalDateTime.now();
        addGrants(recipeId, RecipeGrant.TYPE_ROLE, RecipeGrant.PERM_MANAGE, req.getManageRoles(), now);
        addGrants(recipeId, RecipeGrant.TYPE_ROLE, RecipeGrant.PERM_USE, req.getUseRoles(), now);
        addGrants(recipeId, RecipeGrant.TYPE_USER, RecipeGrant.PERM_MANAGE, req.getManageUsers(), now);
        addGrants(recipeId, RecipeGrant.TYPE_USER, RecipeGrant.PERM_USE, req.getUseUsers(), now);
    }

    private void addGrants(Long recipeId, String type, String permission,
                           List<String> principals, LocalDateTime now) {
        if (principals == null || principals.isEmpty()) {
            return;
        }
        new LinkedHashSet<>(principals).stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .forEach(id -> {
                    RecipeGrant grant = new RecipeGrant();
                    grant.setRecipeId(recipeId);
                    grant.setPrincipalType(type);
                    grant.setPrincipalId(id);
                    grant.setPermission(permission);
                    grant.setCreateTime(now);
                    recipeGrantMapper.insert(grant);
                });
    }

    /**
     * 与配方相关的角色编码：持 {@code recipe:manage} / {@code recipe:use}，或已有配方授权行的角色。
     *
     * <p>候选只给这些角色。发版、系统配置、菜单占位等角色与配方无关，出现在下拉里极易配错对象；
     * 已授过配方的角色也一并保留，否则历史配置在编辑器里会「消失」，既看不到也取消不了。
     */
    private Set<String> recipeRelatedRoleCodes() {
        Set<String> codes = new LinkedHashSet<>();
        List<String> withPermission = roleMapper.listRoleCodesWithPermissions(
                List.of(Permission.RECIPE_MANAGE, Permission.RECIPE_USE));
        if (withPermission != null) {
            withPermission.stream().filter(StringUtils::hasText).map(String::trim).forEach(codes::add);
        }
        List<RecipeGrant> roleGrants = recipeGrantMapper.selectList(
                new QueryWrapper<RecipeGrant>().eq("principal_type", RecipeGrant.TYPE_ROLE));
        if (roleGrants != null) {
            roleGrants.stream()
                    .filter(g -> g != null && StringUtils.hasText(g.getPrincipalId()))
                    .map(RecipeGrant::getPrincipalId)
                    .map(String::trim)
                    .forEach(codes::add);
        }
        return codes;
    }

    /** 该配方的管理权：全局管理、profile 继承，或本配方 MANAGE 授权行命中。 */
    private void requireManageRecipe(Recipe recipe, OidcPrincipal principal) {
        if (RecipeAcl.isGlobalManage(principal)) {
            return;
        }
        List<RecipeGrant> grants = loadGrantsByRecipeId(recipe.getId());
        if (!RecipeAcl.canManage(principal, grants, resolve(principal), recipe.getSuggestedProfile())) {
            throw new AccessDeniedException("没有该配方的管理权限");
        }
    }

    /** 新建配方的准入：全局管理、任意 profile 管理权，或任意配方上的 MANAGE 授权行。 */
    private boolean canCreateRecipe(OidcPrincipal principal) {
        if (RecipeAcl.isGlobalManage(principal)) {
            return true;
        }
        if (resolve(principal).anyManage()) {
            return true;
        }
        return hitsAnyManageGrant(principal);
    }

    private boolean hitsAnyManageGrant(OidcPrincipal principal) {
        if (principal == null) {
            return false;
        }
        String sub = principal.stableId();
        List<String> roles = principal.roles();
        boolean hasSub = StringUtils.hasText(sub);
        boolean hasRoles = roles != null && !roles.isEmpty();
        if (!hasSub && !hasRoles) {
            return false;
        }
        QueryWrapper<RecipeGrant> qw = new QueryWrapper<RecipeGrant>()
                .eq("permission", RecipeGrant.PERM_MANAGE);
        qw.and(w -> {
            if (hasSub) {
                w.eq("principal_type", RecipeGrant.TYPE_USER).eq("principal_id", sub);
            }
            if (hasRoles) {
                if (hasSub) {
                    w.or();
                }
                w.eq("principal_type", RecipeGrant.TYPE_ROLE).in("principal_id", roles);
            }
        });
        return recipeGrantMapper.selectCount(qw) > 0;
    }

    private void requireConsoleClient(OidcPrincipal principal) {
        if (accessGuard != null && !accessGuard.isConsoleClient(principal)) {
            throw new AccessDeniedException("该接口仅允许管控端调用");
        }
    }

    /** 旧签名调用点已由 accessGuard.requireConsole 校验；单测 mock 返回 null 时补一个管理员身份。 */
    private OidcPrincipal legacyPrincipal(OidcPrincipal principal) {
        if (principal != null) {
            return principal;
        }
        return new OidcPrincipal("system", "system", "system", "", "console", "", 0L,
                List.of(), List.of(Permission.RECIPE_MANAGE));
    }
}
