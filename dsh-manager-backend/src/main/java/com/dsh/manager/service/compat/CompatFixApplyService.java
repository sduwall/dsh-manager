package com.dsh.manager.service.compat;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.dsh.manager.common.DshVersionRange;
import com.dsh.manager.domain.dto.CompatFixProposal;
import com.dsh.manager.domain.entity.ProfileAsset;
import com.dsh.manager.domain.entity.Recipe;
import com.dsh.manager.domain.entity.Workspace;
import com.dsh.manager.repository.ProfileAssetMapper;
import com.dsh.manager.repository.RecipeMapper;
import com.dsh.manager.repository.WorkspaceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 版本修正工单的「生效」执行器：真正写配方/工作台数据。
 *
 * <p>单独成 bean 并开 {@code REQUIRES_NEW} 事务，是为了让「审批状态」与「数据变更」
 * 各自独立提交/回滚：数据改失败时只回滚数据，工单还能落在 APPLY_FAILED 等管理员重试，
 * 而不是被外层事务一起回滚成「什么都没发生」。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompatFixApplyService {

    private static final String OWNER_RECIPE = "RECIPE";
    private static final String OWNER_WORKSPACE = "WORKSPACE";

    private final ProfileAssetMapper profileAssetMapper;
    private final RecipeMapper recipeMapper;
    private final WorkspaceMapper workspaceMapper;

    /**
     * 按建议改写目标目录数据，返回给人看的变更摘要。
     *
     * <p>安装规格用「整行完全相等」做条件（{@code spec = fromSpec}），天然幂等：
     * 别人已经改过就命中 0 行，不报错也不误伤同名的其它包。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String apply(String targetType, String targetCode, CompatFixProposal proposal) {
        Long ownerId = resolveOwnerId(targetType, targetCode);
        if (ownerId == null) {
            throw new IllegalStateException("目标 " + targetCode + " 已不存在");
        }
        List<String> changes = new ArrayList<>();
        int patched = 0;
        for (CompatFixProposal.Patch patch : proposal.getAssetPatches()) {
            if (patch == null || isBlank(patch.getFromSpec()) || isBlank(patch.getToSpec())) {
                continue;
            }
            if (patch.getFromSpec().equals(patch.getToSpec())) {
                continue;
            }
            UpdateWrapper<ProfileAsset> uw = new UpdateWrapper<>();
            uw.eq("owner_type", targetType);
            uw.eq("owner_id", ownerId);
            uw.eq("spec", patch.getFromSpec().trim());
            uw.set("spec", patch.getToSpec().trim());
            uw.set("update_time", LocalDateTime.now());
            int hit = profileAssetMapper.update(null, uw);
            patched += hit;
            if (hit == 0) {
                // 已被人改过：不报错，如实写进摘要，避免把「无需再改」当失败。
                changes.add(patch.getFromSpec() + " 已不存在（可能已被他人更新）");
            }
        }
        String range = proposal.getTargetRange();
        if (!isBlank(range)) {
            DshVersionRange parsed = DshVersionRange.parse(range.trim());
            UpdateWrapper<Recipe> rw = new UpdateWrapper<>();
            rw.eq("id", ownerId);
            rw.set("dsh_version_range", parsed.toString());
            rw.set("update_time", LocalDateTime.now());
            if (OWNER_RECIPE.equals(targetType)) {
                recipeMapper.update(null, rw);
            } else {
                UpdateWrapper<Workspace> ww = new UpdateWrapper<>();
                ww.eq("id", ownerId);
                ww.set("dsh_version_range", parsed.toString());
                ww.set("update_time", LocalDateTime.now());
                workspaceMapper.update(null, ww);
            }
            changes.add("适用区间 → " + parsed);
        }
        if (patched > 0) {
            changes.add("替换安装规格 " + patched + " 处");
        }
        if (changes.isEmpty()) {
            throw new IllegalStateException("没有任何可生效的变更（目标数据已被更新？）");
        }
        log.info("[CompatFix] 目标 {} {} 已生效：{}", targetType, targetCode, changes);
        return String.join("；", changes);
    }

    private Long resolveOwnerId(String targetType, String targetCode) {
        if (OWNER_RECIPE.equals(targetType)) {
            QueryWrapper<Recipe> qw = new QueryWrapper<>();
            qw.eq("recipe_code", targetCode);
            Recipe r = recipeMapper.selectOne(qw);
            return r == null ? null : r.getId();
        }
        QueryWrapper<Workspace> qw = new QueryWrapper<>();
        qw.eq("workspace_code", targetCode);
        Workspace w = workspaceMapper.selectOne(qw);
        return w == null ? null : w.getId();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
