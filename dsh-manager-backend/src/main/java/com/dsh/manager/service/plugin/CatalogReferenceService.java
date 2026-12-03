package com.dsh.manager.service.plugin;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.entity.ProfileAsset;
import com.dsh.manager.domain.entity.Recipe;
import com.dsh.manager.domain.entity.Workspace;
import com.dsh.manager.domain.vo.CatalogDeleteResultVO;
import com.dsh.manager.domain.vo.CatalogRefsVO;
import com.dsh.manager.domain.vo.CatalogVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.repository.RecipeMapper;
import com.dsh.manager.repository.WorkspaceMapper;
import com.dsh.manager.service.asset.ProfileAssetService;
import com.dsh.manager.service.push.ForceOfflineNotifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 插件/技能的引用关系（引用明细、受控删除、强制删除）。
 *
 * <p>引用落在 {@code tbl_profile_asset}：一能力一行，行上带 {@code cap_type} +
 * {@code cap_code} / {@code entry_id}，所以反查走索引，不再扫表解析 JSON 文本。
 *
 * <p>删除规则：
 * <ul>
 *   <li>被引用且未强制 → 拒绝删除，抛出 {@link ErrorCode#CATALOG_IN_USE} 并列出引用方；</li>
 *   <li>强制删除 → 直接删掉命中的引用行（工作台白名单、配方包清单同步失效），再删目录，
 *       最后通知并断开正在使用这些工作台/配置的客户端。</li>
 * </ul>
 *
 * <p>口径：手工输入且当时未命中目录的配方规格存为 {@code cap_type} 空串，正常情况下不参与引用匹配；
 * 若它恰好等于该条目现在的安装规格，仍然算引用（避免删掉包把还在用的配方弄坏）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CatalogReferenceService {

    private static final String FIELD_PLUGIN = "PLUGIN";
    private static final String FIELD_SKILL = "SKILL";

    private static final String OWNER_WORKSPACE = ProfileAsset.OWNER_WORKSPACE;
    private static final String OWNER_RECIPE = ProfileAsset.OWNER_RECIPE;

    private final WorkspaceMapper workspaceMapper;
    private final RecipeMapper recipeMapper;
    private final PluginService pluginService;
    private final ProfileAssetService profileAssetService;
    private final ForceOfflineNotifier notifier;

    /** 查询引用明细；未被引用时 total=0、workspaces 为空列表。 */
    public CatalogRefsVO references(String capType, Long id) {
        CatalogVO catalog = requireCatalog(capType, id);
        return scan(catalog);
    }

    /**
     * 删除目录条目（含所有版本包）。
     *
     * @param force false 时被引用即拒绝；true 时清理引用并强制下线受影响客户端
     */
    @Transactional(rollbackFor = Exception.class)
    public CatalogDeleteResultVO delete(String capType, Long id, boolean force, String reason) {
        CatalogVO catalog = requireCatalog(capType, id);
        CatalogRefsVO refs = scan(catalog);

        CatalogDeleteResultVO result = new CatalogDeleteResultVO();
        result.setId(catalog.getId());
        result.setCapCode(catalog.getCapCode());
        result.setCapType(catalog.getCapType());
        result.setForced(force);

        if (!force && (refs.getTotal() > 0 || refs.getRecipeTotal() > 0)) {
            throw new BizException(ErrorCode.CATALOG_IN_USE, "「" + catalog.getCapCode() + "」仍被 "
                    + describeRefs(refs) + "，请先解除引用，或使用强制删除");
        }

        // 强制删除：按能力标识整批摘除引用行（工作台 + 配方一起），不再逐条回写 JSON 列。
        int detachedWorkspaceRows = profileAssetService.deleteByCap(
                refCapType(catalog.getCapType()), matchCodes(catalog), matchEntryIds(catalog));
        // 兜底：配方里手工输入的同一规格也一并摘掉，否则客户端会拉到一个已不存在的包。
        int detachedManualRows = profileAssetService.deleteBySpecs(OWNER_RECIPE, manualSpecsOf(refs));

        pluginService.deleteCatalog(catalog.getCapType(), id);

        result.setRemovedWorkspaceCount(refs.getTotal());
        result.setRemovedRecipeCount(refs.getRecipeTotal());
        result.setWorkspaceCodes(refs.getWorkspaces().stream()
                .map(CatalogRefsVO.WorkspaceRef::getWorkspaceCode).distinct().collect(Collectors.toList()));
        result.setRecipeCodes(refs.getRecipes().stream()
                .map(CatalogRefsVO.RecipeRef::getRecipeCode).distinct().collect(Collectors.toList()));

        // 配方按 suggested_profile 建 profile，因此它的 profile 也要一起下线
        Set<String> profiles = new LinkedHashSet<>(refs.getProfileCodes());
        for (CatalogRefsVO.RecipeRef ref : refs.getRecipes()) {
            if (StringUtils.hasText(ref.getSuggestedProfile())) {
                profiles.add(ref.getSuggestedProfile().trim());
            }
        }
        result.setProfileCodes(new ArrayList<>(profiles));

        if (force && (refs.getTotal() > 0 || refs.getRecipeTotal() > 0)) {
            String noticeReason = StringUtils.hasText(reason) ? reason
                    : "插件或技能「" + catalog.getCapCode() + "」已被管理员强制删除，请重新获取工作台/配置";
            try {
                int kicked = notifier.forceOffline(result.getProfileCodes(), result.getWorkspaceCodes(),
                        catalog.getCapCode(), noticeReason);
                result.setNotifiedClientCount(kicked);
            } catch (Exception e) {
                // 通知失败不影响删除结果：客户端启动拉取与定时同步会兜底
                log.warn("[Catalog] 强制下线通知失败 capCode={} err={}", catalog.getCapCode(), e.getMessage());
                result.setNotice("强制下线通知失败：" + e.getMessage());
            }
        }
        log.info("[Catalog] 删除 capType={} capCode={} force={} 清理工作台={} 配方={} 引用行={}/{} 下线客户端={}",
                catalog.getCapType(), catalog.getCapCode(), force, result.getRemovedWorkspaceCount(),
                result.getRemovedRecipeCount(), detachedWorkspaceRows, detachedManualRows,
                result.getNotifiedClientCount());
        return result;
    }

    /** 按能力标识查引用行，组装引用明细（工作台、配方、隐式不受限工作台）。 */
    private CatalogRefsVO scan(CatalogVO catalog) {
        CatalogRefsVO vo = new CatalogRefsVO();
        vo.setId(catalog.getId());
        vo.setCapCode(catalog.getCapCode());
        vo.setCapType(catalog.getCapType());
        vo.setEntryId(catalog.getEntryId());
        vo.setName(catalog.getName());

        String capType = refCapType(catalog.getCapType());
        List<ProfileAsset> rows = matchedRows(catalog);

        // ---- 工作台：命中行的 owner 即显式引用；同类型一条引用行都没有的工作台视为"不裁剪" ----
        Set<Long> workspaceIds = new LinkedHashSet<>();
        Set<Long> recipeIds = new LinkedHashSet<>();
        for (ProfileAsset row : rows) {
            if (OWNER_WORKSPACE.equals(row.getOwnerType())) {
                workspaceIds.add(row.getOwnerId());
            } else if (OWNER_RECIPE.equals(row.getOwnerType())) {
                recipeIds.add(row.getOwnerId());
            }
        }

        Set<String> profiles = new LinkedHashSet<>();
        List<Workspace> allWorkspaces = workspaceMapper.selectList(new QueryWrapper<Workspace>()
                .orderByAsc("sort_order").orderByAsc("id"));
        Set<Long> hasRefCap = profileAssetService.ownersHavingCap(OWNER_WORKSPACE, capType);
        Set<String> implicitCodes = new LinkedHashSet<>();
        Set<String> implicitProfiles = new LinkedHashSet<>();
        for (Workspace w : allWorkspaces) {
            if (!hasRefCap.contains(w.getId())) {
                if (StringUtils.hasText(w.getWorkspaceCode())) {
                    implicitCodes.add(w.getWorkspaceCode());
                }
                if (StringUtils.hasText(w.getProfileCode())) {
                    implicitProfiles.add(w.getProfileCode().trim());
                }
            }
            if (!workspaceIds.contains(w.getId())) {
                continue;
            }
            CatalogRefsVO.WorkspaceRef ref = new CatalogRefsVO.WorkspaceRef();
            ref.setId(w.getId());
            ref.setWorkspaceCode(w.getWorkspaceCode());
            ref.setProfileCode(w.getProfileCode());
            ref.setTitleZh(w.getTitleZh());
            ref.setStatus(w.getStatus());
            ref.setRefField(capType);
            vo.getWorkspaces().add(ref);
            if (StringUtils.hasText(w.getProfileCode())) {
                profiles.add(w.getProfileCode().trim());
            }
        }
        vo.setTotal(vo.getWorkspaces().size());
        vo.setImplicitTotal(implicitCodes.size());
        vo.setImplicitWorkspaceCodes(new ArrayList<>(implicitCodes));
        vo.setImplicitProfileCodes(new ArrayList<>(implicitProfiles));

        // ---- 配方：一条包规格一行，命中即引用；bundleSpec 回显命中的那条规格 ----
        if (!recipeIds.isEmpty()) {
            Map<Long, Recipe> recipes = recipeMapper.selectList(new QueryWrapper<Recipe>()
                            .in("id", recipeIds).orderByAsc("sort_order").orderByAsc("id"))
                    .stream().collect(Collectors.toMap(Recipe::getId, r -> r, (a, b) -> a,
                            LinkedHashMap::new));
            for (ProfileAsset row : rows) {
                if (!OWNER_RECIPE.equals(row.getOwnerType())) {
                    continue;
                }
                Recipe r = recipes.get(row.getOwnerId());
                if (r == null) {
                    continue;
                }
                CatalogRefsVO.RecipeRef ref = new CatalogRefsVO.RecipeRef();
                ref.setId(r.getId());
                ref.setRecipeCode(r.getRecipeCode());
                ref.setTitleZh(r.getTitleZh());
                ref.setSuggestedProfile(r.getSuggestedProfile());
                ref.setStatus(r.getStatus());
                ref.setBundleSpec(row.getSpec());
                vo.getRecipes().add(ref);
                if (StringUtils.hasText(r.getSuggestedProfile())) {
                    profiles.add(r.getSuggestedProfile().trim());
                }
            }
        }
        vo.setRecipeTotal(vo.getRecipes().size());
        vo.setProfileCodes(new ArrayList<>(profiles));
        return vo;
    }

    /** 命中行：能力标识匹配的行 + 配方里"同规格但当时没命中目录"的手工行。 */
    private List<ProfileAsset> matchedRows(CatalogVO catalog) {
        List<ProfileAsset> rows = new ArrayList<>(profileAssetService.findByCap(
                refCapType(catalog.getCapType()), matchCodes(catalog), matchEntryIds(catalog)));
        if (FIELD_PLUGIN.equals(refCapType(catalog.getCapType())) && StringUtils.hasText(catalog.getInstallSpec())) {
            // 手工规格兜底：配方里可能早已手写了同一个包（当时目录还没有这条记录）
            Set<String> keys = Set.of(catalog.getInstallSpec().trim());
            Set<String> seenOwners = rows.stream()
                    .filter(r -> OWNER_RECIPE.equals(r.getOwnerType()))
                    .map(r -> r.getOwnerId() + "|" + r.getSpec())
                    .collect(Collectors.toSet());
            for (ProfileAsset row : profileAssetService.listManual(OWNER_RECIPE)) {
                if (sameSpec(row.getSpec(), keys) && !seenOwners.contains(row.getOwnerId() + "|" + row.getSpec())) {
                    rows.add(row);
                }
            }
        }
        return rows;
    }

    /** 强制删除时要一并摘掉的手工配方规格（只在确有引用时返回，避免无谓写库）。 */
    private List<String> manualSpecsOf(CatalogRefsVO refs) {
        List<String> specs = new ArrayList<>();
        for (CatalogRefsVO.RecipeRef ref : refs.getRecipes()) {
            if (StringUtils.hasText(ref.getBundleSpec()) && !specs.contains(ref.getBundleSpec())) {
                specs.add(ref.getBundleSpec());
            }
        }
        return specs;
    }

    private CatalogVO requireCatalog(String capType, Long id) {
        CatalogVO catalog = pluginService.findCatalog(capType, id);
        if (catalog == null) {
            throw new BizException(ErrorCode.CATALOG_NOT_FOUND, "插件或技能不存在: id=" + id);
        }
        return catalog;
    }

    /** 引用行上的能力类型：SKILL/RECIPE 都落技能表，其余一律 PLUGIN。 */
    private static String refCapType(String capType) {
        return capType != null && ("SKILL".equalsIgnoreCase(capType) || "RECIPE".equalsIgnoreCase(capType))
                ? FIELD_SKILL : FIELD_PLUGIN;
    }

    private static Set<String> matchCodes(CatalogVO catalog) {
        Set<String> codes = new LinkedHashSet<>();
        if (StringUtils.hasText(catalog.getCapCode())) {
            codes.add(catalog.getCapCode().trim());
        }
        return codes;
    }

    private static Set<String> matchEntryIds(CatalogVO catalog) {
        Set<String> ids = new LinkedHashSet<>();
        if (StringUtils.hasText(catalog.getEntryId())) {
            ids.add(catalog.getEntryId().trim());
        }
        return ids;
    }

    private static String workspaceCodesText(CatalogRefsVO refs) {
        return refs.getWorkspaces().stream().map(CatalogRefsVO.WorkspaceRef::getWorkspaceCode)
                .distinct().collect(Collectors.joining("、"));
    }

    private static String recipeCodesText(CatalogRefsVO refs) {
        return refs.getRecipes().stream().map(CatalogRefsVO.RecipeRef::getRecipeCode)
                .distinct().collect(Collectors.joining("、"));
    }

    /** 引用摘要文案：工作台与配方分开计数，便于管理员定位。 */
    private static String describeRefs(CatalogRefsVO refs) {
        List<String> parts = new ArrayList<>();
        if (refs.getTotal() > 0) {
            parts.add(refs.getTotal() + " 个工作台（" + workspaceCodesText(refs) + "）");
        }
        if (refs.getRecipeTotal() > 0) {
            parts.add(refs.getRecipeTotal() + " 个配方（" + recipeCodesText(refs) + "）");
        }
        return String.join("、", parts);
    }

    /**
     * 包规格比对：完全相同，或去掉版本号后包名相同。
     *
     * <p>例如 {@code @scope/pkg@1.0.0} 与 {@code @scope/pkg@^2.0.0} 视为同一个包。
     */
    static boolean sameSpec(String bundle, Set<String> keys) {
        if (!StringUtils.hasText(bundle)) {
            return false;
        }
        String b = bundle.trim();
        String name = packageName(b);
        for (String key : keys) {
            if (b.equals(key) || (!name.isEmpty() && name.equals(packageName(key)))) {
                return true;
            }
        }
        return false;
    }

    /** 取包名（去掉 @version 后缀），兼容 scoped 包。 */
    private static String packageName(String spec) {
        String s = spec.trim();
        if (s.isEmpty()) {
            return s;
        }
        if (s.startsWith("@")) {
            int slash = s.indexOf('/');
            int at = s.indexOf('@', 1);
            return slash > 0 && at > slash ? s.substring(0, at) : s;
        }
        int at = s.indexOf('@');
        return at > 0 ? s.substring(0, at) : s;
    }
}
