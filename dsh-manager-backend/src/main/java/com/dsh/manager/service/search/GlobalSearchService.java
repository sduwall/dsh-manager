package com.dsh.manager.service.search;

import com.dsh.manager.domain.vo.SearchResultVO;
import com.dsh.manager.domain.vo.SearchRow;
import com.dsh.manager.repository.SearchMapper;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.function.Supplier;

/**
 * 全局搜索：跨用户/插件/配方/工作台/模型/反馈/公告/工单，按权限裁剪结果。
 *
 * <p>安全模型：<b>没有某模块权限就不查该表</b>，而不是查完再过滤——
 * 既能避免无权限的人靠「有没有结果」探测数据，也省掉用不上的查询。
 *
 * <p>失败容忍：任一模块 SQL 异常只让该分组为空，不影响其它分组（搜索是辅助功能，
 * 不该因为一张表结构没同步就整体 500）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GlobalSearchService {

    /** 关键词最短长度：一个字搜索命中太宽，反而拖慢响应。 */
    private static final int MIN_KEYWORD = 2;

    private final SearchMapper searchMapper;

    public SearchResultVO search(String keyword, OidcPrincipal principal) {
        SearchResultVO result = new SearchResultVO();
        if (keyword == null || keyword.trim().length() < MIN_KEYWORD || principal == null) {
            return result;
        }
        String q = keyword.trim();

        if (principal.hasPermission(Permission.USER_LIST)) {
            addGroup(result, "user", "用户", () -> searchMapper.searchUsers(q), "/users");
        }
        if (principal.hasPermission(Permission.PLUGIN_MANAGE)) {
            addGroup(result, "plugin", "插件市场", () -> searchMapper.searchPlugins(q), "/plugins");
        }
        if (principal.hasPermission(Permission.RECIPE_MANAGE)) {
            addGroup(result, "recipe", "配方", () -> searchMapper.searchRecipes(q), "/recipes");
        }
        if (principal.hasPermission(Permission.WORKSPACE_MANAGE)) {
            addGroup(result, "workspace", "工作台", () -> searchMapper.searchWorkspaces(q), "/workspaces");
        }
        if (principal.hasPermission(Permission.MODEL_MANAGE)) {
            addGroup(result, "model", "模型", () -> searchMapper.searchModels(q), "/models");
        }
        if (principal.hasPermission(Permission.FEEDBACK_MANAGE)) {
            addGroup(result, "feedback", "用户反馈", () -> searchMapper.searchFeedback(q), "/feedback");
        }
        if (principal.hasPermission(Permission.NOTICE_MANAGE)) {
            addGroup(result, "notice", "通知公告", () -> searchMapper.searchNotices(q), "/notices");
        }
        if (principal.hasPermission(Permission.COMPAT_FIX_REVIEW)) {
            addGroup(result, "compat", "版本修正工单", () -> searchMapper.searchCompatFixes(q), "/compat-fixes");
        }
        return result;
    }

    private void addGroup(SearchResultVO result, String key, String label,
                          Supplier<List<SearchRow>> query, String path) {
        try {
            List<SearchRow> rows = query.get();
            if (rows == null || rows.isEmpty()) {
                return;
            }
            SearchResultVO.Group group = new SearchResultVO.Group(key, label);
            for (SearchRow row : rows) {
                group.getItems().add(new SearchResultVO.Item(row.getId(), row.getTitle(),
                        row.getSubtitle(), path));
            }
            result.getGroups().add(group);
        } catch (Exception e) {
            log.debug("[Search] 模块 {} 查询失败（忽略该分组）err={}", key, e.getMessage());
        }
    }
}
