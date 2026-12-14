package com.dsh.manager.service.workspace;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.WorkspaceRequest;
import com.dsh.manager.domain.entity.ProfileAsset;
import com.dsh.manager.domain.entity.Workspace;
import com.dsh.manager.domain.entity.WorkspaceGrant;
import com.dsh.manager.domain.entity.WorkspaceRole;
import com.dsh.manager.domain.entity.WorkspaceRoleMember;
import com.dsh.manager.domain.vo.UserVO;
import com.dsh.manager.domain.vo.WorkspaceOptionsVO;
import com.dsh.manager.domain.vo.WorkspaceRoleVO;
import com.dsh.manager.domain.vo.WorkspaceVO;
import com.dsh.manager.exception.AccessDeniedException;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.repository.RoleMapper;
import com.dsh.manager.repository.UserMapper;
import com.dsh.manager.repository.WorkspaceGrantMapper;
import com.dsh.manager.repository.WorkspaceMapper;
import com.dsh.manager.repository.WorkspaceRoleMapper;
import com.dsh.manager.repository.WorkspaceRoleMemberMapper;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.asset.CapabilityCatalogLookup;
import com.dsh.manager.service.asset.ProfileAssetService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 工作台目录服务。
 *
 * <p>读侧两路：客户端只读上架项，管控端读全部状态但按工作台授权过滤。
 * 授权存 {@code tbl_workspace_grant} 关系表，一条授权一行：
 * <ul>
 *   <li>客户端/管控端列表先用一次查询取出当前身份命中的授权行，
 *       再按 workspace_id 分组判定，全程常数次查询、无 N+1；</li>
 *   <li>写侧在同一事务里先删该工作台旧授权行、再按请求重建，避免整列覆盖的并发丢失。</li>
 * </ul>
 *
 * <p>授权主体三类：全局角色（token roles）、用户 stable sub、工作台本地角色成员。
 * 本地角色只归属一个工作台，角色编码可跨工作台重复，因此成员解析结果按 workspace_id 分组，
 * 绝不能跨工作台混用。全局 {@code workspace:manage} 仍是可见可管全部工作台的超级权限。
 *
 * <p>默认拒绝：工作台无任何授权行时，普通用户在客户端与管控端都看不到它。
 * 管理授权隐含使用授权；只有使用授权的用户在管控端只能查看。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkspaceService {

    private static final int STATUS_PUBLISHED = 1;
    private static final int MAX_USER_OPTIONS = 500;

    private final WorkspaceMapper workspaceMapper;
    private final WorkspaceGrantMapper workspaceGrantMapper;
    private final WorkspaceRoleMapper workspaceRoleMapper;
    private final WorkspaceRoleMemberMapper workspaceRoleMemberMapper;
    private final AccessGuard accessGuard;
    private final ProfileAssetService profileAssetService;
    private final CapabilityCatalogLookup catalogLookup;
    private final RoleMapper roleMapper;
    private final UserMapper userMapper;
    private final WorkspaceIconService iconService;

    /** 客户端拉取（旧签名，单测与内部调用用）：仅上架项，按 sort_order 升序。 */
    public List<WorkspaceVO> listPublished() {
        return toVOs(selectPublished());
    }

    /** 客户端拉取：仅上架且当前用户有使用权限，按 sort_order 升序。 */
    public List<WorkspaceVO> listPublished(OidcPrincipal principal) {
        List<Workspace> published = selectPublished();
        Map<Long, Set<String>> localRoles = loadWorkspaceRoleCodes(principal, workspaceIds(published));
        Map<Long, List<WorkspaceGrant>> grantsByWorkspace = loadGrantsForIdentity(published, principal, localRoles);
        List<Workspace> visible = published.stream()
                .filter(w -> WorkspaceAcl.canUse(principal, grantsByWorkspace.get(w.getId()),
                        localRoles.getOrDefault(w.getId(), Set.of())))
                .collect(Collectors.toList());
        return toVOs(visible);
    }

    /** 管控端列表（旧签名，保留既有单测语义）：全状态，要求全局管理权限。 */
    public List<WorkspaceVO> listAll() {
        accessGuard.requireConsole(Permission.WORKSPACE_MANAGE);
        return toVOs(selectAll());
    }

    /** 管控端列表：按工作台授权过滤，并回传 canManage / canUse 与授权组供 UI 控制。 */
    public List<WorkspaceVO> listForConsole(OidcPrincipal principal) {
        requireConsole(principal);
        List<Workspace> all = selectAll();
        Map<Long, Set<String>> localRoles = loadWorkspaceRoleCodes(principal, workspaceIds(all));
        // 一次查当前身份命中的授权行，按工作台分组（无 N+1）。
        Map<Long, List<WorkspaceGrant>> visibleGrants = loadGrantsForIdentity(all, principal, localRoles);
        List<Workspace> visible = all.stream()
                .filter(w -> WorkspaceAcl.canManage(principal, visibleGrants.get(w.getId()),
                        localRoles.getOrDefault(w.getId(), Set.of()))
                        || WorkspaceAcl.canUse(principal, visibleGrants.get(w.getId()),
                        localRoles.getOrDefault(w.getId(), Set.of())))
                .collect(Collectors.toList());
        if (visible.isEmpty()) {
            return Collections.emptyList();
        }
        // 可见工作台的全部授权行再查一次，用于编辑回显；仍是一次批量查询。
        Map<Long, List<WorkspaceGrant>> allGrants = loadAllGrants(visible);
        Map<Long, List<ProfileAsset>> assets = profileAssetService.grouped(
                ProfileAsset.OWNER_WORKSPACE, workspaceIds(visible));
        return visible.stream().map(w -> {
            WorkspaceVO vo = WorkspaceVO.from(w);
            vo.applyAssets(assets.get(w.getId()));
            List<WorkspaceGrant> grants = allGrants.getOrDefault(w.getId(), Collections.emptyList());
            vo.applyGrants(grants);
            Set<String> codes = localRoles.getOrDefault(w.getId(), Set.of());
            vo.setCanManage(WorkspaceAcl.canManage(principal, grants, codes));
            vo.setCanUse(WorkspaceAcl.canUse(principal, grants, codes));
            applyDefaultIcon(vo, w);
            return vo;
        }).collect(Collectors.toList());
    }

    /** 授权编辑器候选：当前工作台本地角色 + 全局用户。不传 workspaceId 时只返回用户。 */
    public WorkspaceOptionsVO options(OidcPrincipal principal) {
        return options(principal, null);
    }

    public WorkspaceOptionsVO options(OidcPrincipal principal, Long workspaceId) {
        requireConsole(principal);
        WorkspaceOptionsVO options = new WorkspaceOptionsVO();
        if (workspaceId != null) {
            requireManageWorkspace(workspaceId, principal);
            options.setRoles(listWorkspaceRoles(workspaceId));
        }
        // 用户选择器不按授权状态过滤（all），避免已过期但仍存在的账号无法被选为成员/负责人。
        options.setUsers(userMapper.selectPage("", "", -1, "all", 0, MAX_USER_OPTIONS).stream()
                .map(u -> {
                    WorkspaceOptionsVO.UserOption option = new WorkspaceOptionsVO.UserOption();
                    option.setSub(u.getSub());
                    option.setUsername(u.getUsername());
                    option.setDisplayName(u.getDisplayName());
                    return option;
                })
                .filter(u -> StringUtils.hasText(u.getSub()))
                .collect(Collectors.toList()));
        return options;
    }

    /** 当前工作台的本地角色视图（含成员），供角色面板与授权下拉共用。 */
    public List<WorkspaceRoleVO> listWorkspaceRoles(Long workspaceId) {
        List<WorkspaceRole> roles = workspaceRoleMapper.selectList(new QueryWrapper<WorkspaceRole>()
                .eq("workspace_id", workspaceId)
                .eq("scene_code", WorkspaceRole.SCENE_WORKSPACE)
                .orderByAsc("role_code"));
        if (roles.isEmpty()) {
            return List.of();
        }
        Map<Long, List<WorkspaceRoleMember>> membersByRole = workspaceRoleMemberMapper
                .selectList(new QueryWrapper<WorkspaceRoleMember>().in("role_id",
                        roles.stream().map(WorkspaceRole::getId).collect(Collectors.toList())))
                .stream().collect(Collectors.groupingBy(WorkspaceRoleMember::getRoleId));
        return roles.stream().map(role -> {
            WorkspaceRoleVO vo = new WorkspaceRoleVO();
            vo.setId(role.getId());
            vo.setWorkspaceId(role.getWorkspaceId());
            vo.setSceneCode(role.getSceneCode());
            vo.setRoleCode(role.getRoleCode());
            vo.setRoleName(role.getRoleName());
            vo.setDescription(role.getDescription());
            vo.setCreateTime(role.getCreateTime());
            vo.setUpdateTime(role.getUpdateTime());
            vo.setMemberSubs(membersByRole.getOrDefault(role.getId(), List.of()).stream()
                    .map(WorkspaceRoleMember::getUserSub)
                    .filter(StringUtils::hasText)
                    .distinct()
                    .collect(Collectors.toList()));
            return vo;
        }).collect(Collectors.toList());
    }

    /** 供角色服务复用：要求当前调用方对该工作台有管理权。 */
    public void requireManageWorkspace(Long workspaceId, OidcPrincipal principal) {
        requireConsole(principal);
        Workspace workspace = workspaceMapper.selectById(workspaceId);
        if (workspace == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工作台不存在: " + workspaceId);
        }
        requireManage(workspace, principal);
    }

    /** 上传图标：返回 64x64 PNG 的 base64，由 save 接口落库。 */
    public String uploadIcon(OidcPrincipal principal, MultipartFile file) {
        requireConsole(principal);
        if (!canGrant(principal)) {
            throw new AccessDeniedException("没有工作台管理权限，无法上传图标");
        }
        return iconService.normalize(file);
    }

    /** 新增或编辑（旧签名，保留既有单测语义）。 */
    @Transactional(rollbackFor = Exception.class)
    public WorkspaceVO save(WorkspaceRequest req) {
        OidcPrincipal principal = legacyPrincipal(accessGuard.requireConsole(Permission.WORKSPACE_MANAGE));
        return saveInternal(req, principal);
    }

    /** 新增或编辑：按目标工作台授权判定管理权；授权行在同一事务内重建。 */
    @Transactional(rollbackFor = Exception.class)
    public WorkspaceVO save(WorkspaceRequest req, OidcPrincipal principal) {
        requireConsole(principal);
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

    private WorkspaceVO saveInternal(WorkspaceRequest req, OidcPrincipal principal) {        validate(req);
        Workspace existing = req.getId() == null ? null : workspaceMapper.selectById(req.getId());
        if (req.getId() != null && existing == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工作台不存在: " + req.getId());
        }
        if (existing != null) {
            requireManage(existing, principal);
        } else if (!canGrant(principal) && !requestGrantsCreator(req, principal)) {
            throw new AccessDeniedException("没有工作台管理权限，无法新增");
        }

        Workspace entity = new Workspace();
        entity.setWorkspaceCode(req.getWorkspaceCode().trim());
        entity.setProfileCode(req.getProfileCode().trim());
        entity.setTitleZh(req.getTitleZh());
        entity.setTitleEn(req.getTitleEn());
        entity.setDescZh(req.getDescZh() == null ? "" : req.getDescZh());
        entity.setDescEn(req.getDescEn() == null ? "" : req.getDescEn());
        entity.setIconBase64(iconOf(req));
        entity.setSortOrder(req.getSortOrder() == null ? 0 : req.getSortOrder());
        entity.setStatus(req.getStatus() == null ? STATUS_PUBLISHED : req.getStatus());
        // 版本区间：空 / * 统一存 *；非法表达式直接按参数错误拒绝，避免脏数据进库。
        entity.setDshVersionRange(versionRangeOf(req.getDshVersionRange()));
        entity.setUpdateTime(LocalDateTime.now());

        QueryWrapper<Workspace> dup = new QueryWrapper<>();
        dup.eq("workspace_code", entity.getWorkspaceCode());
        if (req.getId() != null) {
            dup.ne("id", req.getId());
        }
        if (workspaceMapper.selectCount(dup) > 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工作台唯一码已存在: " + entity.getWorkspaceCode());
        }

        if (req.getId() != null) {
            entity.setId(req.getId());
            workspaceMapper.updateById(entity);
        } else {
            entity.setCreateTime(LocalDateTime.now());
            workspaceMapper.insert(entity);
        }
        // 本地角色必须在当前工作台内存在，避免伪造 principal_id 提权。
        validateWorkspaceRoleCodes(entity.getId(), req.getManageWorkspaceRoles());
        validateWorkspaceRoleCodes(entity.getId(), req.getUseWorkspaceRoles());
        // 授权行随工作台主体同事务重建：先删后插，避免并发整列覆盖。
        replaceGrants(entity.getId(), req);
        // 引用行随工作台主体同事务重建：一能力一行，删旧插新（不改 JSON 整列）。
        List<ProfileAsset> assets = buildAssets(entity.getId(), req.getPluginIds(), req.getSkills(), 0);
        profileAssetService.replace(ProfileAsset.OWNER_WORKSPACE, entity.getId(), assets);
        WorkspaceVO vo = WorkspaceVO.from(entity);
        vo.applyAssets(assets);
        vo.applyGrants(loadGrantsByWorkspaceId(entity.getId()));
        applyDefaultIcon(vo, entity);
        return vo;
    }

    /** 删除（旧签名，保留既有单测语义）。 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        OidcPrincipal principal = legacyPrincipal(accessGuard.requireConsole(Permission.WORKSPACE_MANAGE));
        deleteInternal(id, principal);
    }

    /** 删除：必须有该工作台管理权；主体、授权行、本地角色与成员同事务删除。 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, OidcPrincipal principal) {
        requireConsole(principal);
        deleteInternal(id, principal);
    }

    private void deleteInternal(Long id, OidcPrincipal principal) {
        if (id == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工作台 id 不能为空");
        }
        Workspace existing = workspaceMapper.selectById(id);
        if (existing == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工作台不存在: " + id);
        }
        requireManage(existing, principal);
        profileAssetService.deleteByOwner(ProfileAsset.OWNER_WORKSPACE, id);
        workspaceGrantMapper.delete(grantQuery().eq("workspace_id", id));
        List<WorkspaceRole> roles = workspaceRoleMapper.selectList(
                new QueryWrapper<WorkspaceRole>().eq("workspace_id", id));
        if (!roles.isEmpty()) {
            List<Long> roleIds = roles.stream().map(WorkspaceRole::getId).collect(Collectors.toList());
            workspaceRoleMemberMapper.delete(new QueryWrapper<WorkspaceRoleMember>().in("role_id", roleIds));
            workspaceRoleMapper.delete(new QueryWrapper<WorkspaceRole>().eq("workspace_id", id));
        }
        workspaceMapper.deleteById(id);
    }

    private List<Workspace> selectPublished() {
        QueryWrapper<Workspace> qw = new QueryWrapper<>();
        qw.eq("status", STATUS_PUBLISHED);
        qw.orderByAsc("sort_order").orderByAsc("id");
        return workspaceMapper.selectList(qw);
    }

    private List<Workspace> selectAll() {
        QueryWrapper<Workspace> qw = new QueryWrapper<>();
        qw.orderByAsc("sort_order").orderByAsc("id");
        return workspaceMapper.selectList(qw);
    }

    private static List<Long> workspaceIds(Collection<Workspace> workspaces) {
        if (workspaces == null || workspaces.isEmpty()) {
            return List.of();
        }
        return workspaces.stream().map(Workspace::getId).filter(java.util.Objects::nonNull).distinct()
                .collect(Collectors.toList());
    }

    /** 列表统一出口：一次批量查询取全部工作台的引用行，再回填插件/技能数组（无 N+1）。 */
    private List<WorkspaceVO> toVOs(List<Workspace> workspaces) {
        if (workspaces == null || workspaces.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Long, List<ProfileAsset>> assets = profileAssetService.grouped(
                ProfileAsset.OWNER_WORKSPACE, workspaceIds(workspaces));
        return workspaces.stream().map(w -> {
            WorkspaceVO vo = WorkspaceVO.from(w);
            vo.applyAssets(assets.get(w.getId()));
            applyDefaultIcon(vo, w);
            return vo;
        }).collect(Collectors.toList());
    }

    /**
     * 读出兜底：图标为空（历史行、直接改库、导入的行）也一定回一个「标题首字」默认图标。
     *
     * <p>只影响响应，不写库：写入路径 {@code iconOf} 负责把默认图标落库，
     * 这里保证任何存量数据都不会给客户端吐出空图标。
     */
    private void applyDefaultIcon(WorkspaceVO vo, Workspace workspace) {
        if (vo == null || workspace == null || StringUtils.hasText(vo.getIconBase64())) {
            return;
        }
        vo.setIconBase64(iconService.defaultIcon(iconLabel(workspace.getTitleZh(), workspace.getWorkspaceCode())));
    }

    /**
     * 按工作台分组解析当前用户持有的工作台本地角色编码。
     *
     * <p>角色编码可跨工作台重复，必须按 workspace_id 分组返回，不能拍平成全局集合。
     * 两次批量查询：先按 user_sub 取成员行，再按 role_id + workspace_id 取角色定义。
     */
    private Map<Long, Set<String>> loadWorkspaceRoleCodes(OidcPrincipal principal, Collection<Long> workspaceIds) {
        if (principal == null || !StringUtils.hasText(principal.stableId())
                || workspaceIds == null || workspaceIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<WorkspaceRoleMember> members = workspaceRoleMemberMapper.selectList(
                new QueryWrapper<WorkspaceRoleMember>().eq("user_sub", principal.stableId()));
        if (members == null || members.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> roleIds = members.stream().map(WorkspaceRoleMember::getRoleId)
                .filter(java.util.Objects::nonNull).distinct().collect(Collectors.toList());
        if (roleIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<WorkspaceRole> roles = workspaceRoleMapper.selectList(new QueryWrapper<WorkspaceRole>()
                .in("id", roleIds)
                .eq("scene_code", WorkspaceRole.SCENE_WORKSPACE)
                .in("workspace_id", workspaceIds));
        if (roles == null || roles.isEmpty()) {
            return Collections.emptyMap();
        }
        return roles.stream().collect(Collectors.groupingBy(
                WorkspaceRole::getWorkspaceId,
                Collectors.mapping(WorkspaceRole::getRoleCode, Collectors.toSet())));
    }

    private static Set<String> flattenCodes(Map<Long, Set<String>> codesByWorkspace) {
        if (codesByWorkspace == null || codesByWorkspace.isEmpty()) {
            return Set.of();
        }
        return codesByWorkspace.values().stream().flatMap(Collection::stream)
                .filter(StringUtils::hasText).collect(Collectors.toSet());
    }

    /**
     * 一次查询取出当前身份（stable sub / 全局角色 / 工作台本地角色）命中的授权行，按工作台分组。
     */
    private Map<Long, List<WorkspaceGrant>> loadGrantsForIdentity(List<Workspace> workspaces,
                                                                  OidcPrincipal principal,
                                                                  Map<Long, Set<String>> localRoles) {
        return loadGrantsForIdentity(workspaces, principal, flattenCodes(localRoles));
    }

    private Map<Long, List<WorkspaceGrant>> loadGrantsForIdentity(List<Workspace> workspaces,
                                                                  OidcPrincipal principal,
                                                                  Set<String> localRoleCodes) {
        if (workspaces.isEmpty()) {
            return Collections.emptyMap();
        }
        if (principal == null) {
            return Collections.emptyMap();
        }
        String sub = principal.stableId();
        List<String> roles = principal.roles();
        boolean hasSub = StringUtils.hasText(sub);
        boolean hasRoles = roles != null && !roles.isEmpty();
        boolean hasLocal = localRoleCodes != null && !localRoleCodes.isEmpty();
        if (!hasSub && !hasRoles && !hasLocal) {
            return Collections.emptyMap();
        }
        QueryWrapper<WorkspaceGrant> qw = grantQuery().in("workspace_id", workspaceIds(workspaces));
        qw.and(w -> {
            if (hasSub) {
                w.eq("principal_type", WorkspaceGrant.TYPE_USER).eq("principal_id", sub);
            }
            if (hasRoles) {
                if (hasSub) {
                    w.or();
                }
                w.eq("principal_type", WorkspaceGrant.TYPE_ROLE).in("principal_id", roles);
            }
            if (hasLocal) {
                if (hasSub || hasRoles) {
                    w.or();
                }
                w.eq("principal_type", WorkspaceGrant.TYPE_WORKSPACE_ROLE).in("principal_id", localRoleCodes);
            }
        });
        return groupByWorkspace(workspaceGrantMapper.selectList(qw));
    }

    /** 取单个工作台的全部授权行，用于保存后回显。 */
    private List<WorkspaceGrant> loadGrantsByWorkspaceId(Long workspaceId) {
        if (workspaceId == null) {
            return Collections.emptyList();
        }
        List<WorkspaceGrant> grants = workspaceGrantMapper.selectList(
                grantQuery().eq("workspace_id", workspaceId));
        return grants == null ? Collections.emptyList() : grants;
    }

    /** 批量取给定工作台的全部授权行，用于管控端编辑回显。 */
    private Map<Long, List<WorkspaceGrant>> loadAllGrants(List<Workspace> workspaces) {
        if (workspaces.isEmpty()) {
            return Collections.emptyMap();
        }
        QueryWrapper<WorkspaceGrant> qw = grantQuery().in("workspace_id", workspaceIds(workspaces));
        return groupByWorkspace(workspaceGrantMapper.selectList(qw));
    }

    private Map<Long, List<WorkspaceGrant>> groupByWorkspace(List<WorkspaceGrant> grants) {
        if (grants == null || grants.isEmpty()) {
            return Collections.emptyMap();
        }
        return grants.stream().collect(Collectors.groupingBy(
                WorkspaceGrant::getWorkspaceId,
                Collectors.toList()));
    }

    private QueryWrapper<WorkspaceGrant> grantQuery() {
        return new QueryWrapper<>();
    }

    /** 删除旧授权行后按请求重建 6 组授权（去重、去空白）。 */
    private void replaceGrants(Long workspaceId, WorkspaceRequest req) {
        workspaceGrantMapper.delete(grantQuery().eq("workspace_id", workspaceId));
        LocalDateTime now = LocalDateTime.now();
        addGrants(workspaceId, WorkspaceGrant.TYPE_ROLE, WorkspaceGrant.PERM_MANAGE, req.getManageRoles(), now);
        addGrants(workspaceId, WorkspaceGrant.TYPE_ROLE, WorkspaceGrant.PERM_USE, req.getUseRoles(), now);
        addGrants(workspaceId, WorkspaceGrant.TYPE_WORKSPACE_ROLE, WorkspaceGrant.PERM_MANAGE,
                req.getManageWorkspaceRoles(), now);
        addGrants(workspaceId, WorkspaceGrant.TYPE_WORKSPACE_ROLE, WorkspaceGrant.PERM_USE,
                req.getUseWorkspaceRoles(), now);
        addGrants(workspaceId, WorkspaceGrant.TYPE_USER, WorkspaceGrant.PERM_MANAGE, req.getManageUsers(), now);
        addGrants(workspaceId, WorkspaceGrant.TYPE_USER, WorkspaceGrant.PERM_USE, req.getUseUsers(), now);
    }

    private void addGrants(Long workspaceId, String type, String permission,
                           List<String> principals, LocalDateTime now) {
        if (principals == null || principals.isEmpty()) {
            return;
        }
        principals.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .forEach(id -> {
                    WorkspaceGrant grant = new WorkspaceGrant();
                    grant.setWorkspaceId(workspaceId);
                    grant.setPrincipalType(type);
                    grant.setPrincipalId(id);
                    grant.setPermission(permission);
                    grant.setCreateTime(now);
                    workspaceGrantMapper.insert(grant);
                });
    }

    private void validateWorkspaceRoleCodes(Long workspaceId, List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return;
        }
        List<String> clean = codes.stream().filter(StringUtils::hasText).map(String::trim).distinct()
                .collect(Collectors.toList());
        if (clean.isEmpty()) {
            return;
        }
        long count = workspaceRoleMapper.selectCount(new QueryWrapper<WorkspaceRole>()
                .eq("workspace_id", workspaceId)
                .eq("scene_code", WorkspaceRole.SCENE_WORKSPACE)
                .in("role_code", clean));
        if (count != clean.size()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工作台角色不存在或不属于当前工作台：" + clean);
        }
    }

    /** 旧签名调用点已由 accessGuard.requireConsole 校验；单测 mock 返回 null 时补一个管理员身份。 */
    private OidcPrincipal legacyPrincipal(OidcPrincipal principal) {
        if (principal != null) {
            return principal;
        }
        return new OidcPrincipal("system", "system", "system", "", "console", "", 0L,
                List.of(), List.of(Permission.WORKSPACE_MANAGE));
    }

    private void requireConsole(OidcPrincipal principal) {
        if (!accessGuard.isConsoleClient(principal)) {
            throw new AccessDeniedException("该接口仅允许管控端调用");
        }
    }

    /** 管理权判定需要该工作台的授权行；按 (workspace_id, 当前身份) 精确查一次。 */
    private void requireManage(Workspace workspace, OidcPrincipal principal) {
        if (WorkspaceAcl.isSuperAdmin(principal)) {
            return;
        }
        String sub = principal == null ? "" : principal.stableId();
        List<String> roles = principal == null ? List.of() : principal.roles();
        Map<Long, Set<String>> localRoles = loadWorkspaceRoleCodes(principal, List.of(workspace.getId()));
        Set<String> localCodes = localRoles.getOrDefault(workspace.getId(), Set.of());
        QueryWrapper<WorkspaceGrant> qw = grantQuery().eq("workspace_id", workspace.getId()).and(w -> {
            if (StringUtils.hasText(sub)) {
                w.eq("principal_type", WorkspaceGrant.TYPE_USER).eq("principal_id", sub);
            }
            if (roles != null && !roles.isEmpty()) {
                if (StringUtils.hasText(sub)) {
                    w.or();
                }
                w.eq("principal_type", WorkspaceGrant.TYPE_ROLE).in("principal_id", roles);
            }
            if (!localCodes.isEmpty()) {
                if (StringUtils.hasText(sub) || (roles != null && !roles.isEmpty())) {
                    w.or();
                }
                w.eq("principal_type", WorkspaceGrant.TYPE_WORKSPACE_ROLE).in("principal_id", localCodes);
            }
        });
        List<WorkspaceGrant> grants = workspaceGrantMapper.selectList(qw);
        if (!WorkspaceAcl.canManage(principal, grants, localCodes)) {
            throw new AccessDeniedException("没有该工作台的管理权限");
        }
    }

    /** 全局管理权限、用户/角色管理权限，或已能管理任意工作台。 */
    private boolean canGrant(OidcPrincipal principal) {
        if (principal.hasPermission(Permission.WORKSPACE_MANAGE)
                || principal.hasPermission(Permission.USER_LIST)
                || principal.hasPermission(Permission.ROLE_LIST)) {
            return true;
        }
        // 全局角色 / 用户授权：一次查询、命中即返回。
        String sub = principal.stableId();
        List<String> roles = principal.roles();
        QueryWrapper<WorkspaceGrant> qw = grantQuery().eq("permission", WorkspaceGrant.PERM_MANAGE).and(w -> {
            if (StringUtils.hasText(sub)) {
                w.eq("principal_type", WorkspaceGrant.TYPE_USER).eq("principal_id", sub);
            }
            if (roles != null && !roles.isEmpty()) {
                if (StringUtils.hasText(sub)) {
                    w.or();
                }
                w.eq("principal_type", WorkspaceGrant.TYPE_ROLE).in("principal_id", roles);
            }
        });
        if (workspaceGrantMapper.selectCount(qw) > 0) {
            return true;
        }
        return hasWorkspaceRoleManageGrant(principal);
    }

    /** 工作台本地角色管理授权：按 (workspace_id, role_code) 精确配对，避免同名角色跨工作台误命中。 */
    private boolean hasWorkspaceRoleManageGrant(OidcPrincipal principal) {
        if (principal == null || !StringUtils.hasText(principal.stableId())) {
            return false;
        }
        List<WorkspaceRoleMember> members = workspaceRoleMemberMapper.selectList(
                new QueryWrapper<WorkspaceRoleMember>().eq("user_sub", principal.stableId()));
        if (members == null || members.isEmpty()) {
            return false;
        }
        List<Long> roleIds = members.stream().map(WorkspaceRoleMember::getRoleId)
                .filter(java.util.Objects::nonNull).distinct().collect(Collectors.toList());
        if (roleIds.isEmpty()) {
            return false;
        }
        List<WorkspaceRole> roles = workspaceRoleMapper.selectList(new QueryWrapper<WorkspaceRole>()
                .in("id", roleIds).eq("scene_code", WorkspaceRole.SCENE_WORKSPACE));
        if (roles == null || roles.isEmpty()) {
            return false;
        }
        Map<Long, Set<String>> codesByWorkspace = roles.stream().collect(Collectors.groupingBy(
                WorkspaceRole::getWorkspaceId,
                Collectors.mapping(WorkspaceRole::getRoleCode, Collectors.toSet())));
        List<WorkspaceGrant> grants = workspaceGrantMapper.selectList(grantQuery()
                .eq("permission", WorkspaceGrant.PERM_MANAGE)
                .eq("principal_type", WorkspaceGrant.TYPE_WORKSPACE_ROLE)
                .in("workspace_id", codesByWorkspace.keySet())
                .in("principal_id", flattenCodes(codesByWorkspace)));
        if (grants == null || grants.isEmpty()) {
            return false;
        }
        return grants.stream().anyMatch(g ->
                codesByWorkspace.getOrDefault(g.getWorkspaceId(), Set.of()).contains(g.getPrincipalId()));
    }

    /** 新建工作台时，若请求把创建者本人列为管理角色/用户，也允许提交。 */
    private boolean requestGrantsCreator(WorkspaceRequest req, OidcPrincipal principal) {
        boolean roleHit = req.getManageRoles() != null && req.getManageRoles().stream()
                .anyMatch(role -> principal.roles().stream().anyMatch(role::equals));
        boolean userHit = req.getManageUsers() != null
                && req.getManageUsers().contains(principal.stableId());
        return roleHit || userHit;
    }

    private void validate(WorkspaceRequest req) {
        if (req == null || !StringUtils.hasText(req.getWorkspaceCode())
                || !StringUtils.hasText(req.getProfileCode())
                || !StringUtils.hasText(req.getTitleZh()) || !StringUtils.hasText(req.getTitleEn())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工作台唯一码、归属 profile 与中英标题均为必填");
        }
        if (req.getIconBase64() != null && req.getIconBase64().length() > 32 * 1024) {
            throw new BizException(ErrorCode.PARAM_INVALID, "图标 base64 过大，请通过上传接口重新生成");
        }
    }

    /** 把请求里的插件/技能清单转成待落库的引用行（目录里能对上能力码的记 PICKED）。 */    private List<ProfileAsset> buildAssets(Long workspaceId, List<String> pluginIds, List<String> skills,
                                          int startOrder) {
        List<ProfileAsset> assets = new ArrayList<>();
        List<String> plugins = cleanList(pluginIds);
        Map<String, String> pluginCodes = catalogLookup.pluginCapCodesByEntryIds(plugins);
        int order = startOrder;
        for (String plugin : plugins) {
            String capCode = pluginCodes.getOrDefault(plugin, "");
            assets.add(ProfileAsset.of(ProfileAsset.OWNER_WORKSPACE, workspaceId, ProfileAsset.CAP_PLUGIN, plugin,
                    capCode, plugin,
                    capCode.isEmpty() ? ProfileAsset.SOURCE_MANUAL : ProfileAsset.SOURCE_PICKED, order++));
        }
        List<String> skillList = cleanList(skills);
        Map<String, String> skillCodes = catalogLookup.skillCapCodesByEntryIds(skillList);
        for (String skill : skillList) {
            String capCode = skillCodes.getOrDefault(skill, "");
            assets.add(ProfileAsset.of(ProfileAsset.OWNER_WORKSPACE, workspaceId, ProfileAsset.CAP_SKILL, skill,
                    capCode, skill,
                    capCode.isEmpty() ? ProfileAsset.SOURCE_MANUAL : ProfileAsset.SOURCE_PICKED, order++));
        }
        return assets;
    }

    private static List<String> cleanList(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return values.stream().filter(StringUtils::hasText).map(String::trim).distinct()
                .collect(Collectors.toList());
    }

    /**
     * 图标：请求里带了 base64 就原样保留（编辑时前端会回传已有图标）；
     * 留空时按名称首字生成默认图标——所以「清除」等价于回到默认图标，而不是没有图标。
     */
    private String iconOf(WorkspaceRequest req) {
        if (StringUtils.hasText(req.getIconBase64())) {
            return req.getIconBase64();
        }
        return iconService.defaultIcon(iconLabel(req.getTitleZh(), req.getWorkspaceCode()));
    }

    /** 默认图标的取字口径：中文标题优先，没有标题时用工作台码。 */
    private static String iconLabel(String titleZh, String workspaceCode) {
        return StringUtils.hasText(titleZh) ? titleZh : workspaceCode;
    }
}
