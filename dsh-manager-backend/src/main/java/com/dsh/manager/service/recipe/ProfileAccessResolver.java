package com.dsh.manager.service.recipe;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.entity.Workspace;
import com.dsh.manager.domain.entity.WorkspaceGrant;
import com.dsh.manager.repository.WorkspaceGrantMapper;
import com.dsh.manager.repository.WorkspaceMapper;
import com.dsh.manager.service.auth.OidcPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 把「工作台授权」折算成「profile 权限」——单向。
 *
 * <p>产品口径：某个用户只要对某个 profile 下的<b>任一</b>工作台有使用 / 管理权，
 * 就默认对该 profile 有使用 / 管理权，进而默认能用 / 能维护该 profile 下的配方——
 * 管理员不必为一个 profile 的每个配方再逐条授权。
 *
 * <p><b>反向不成立</b>：本类只读 {@code tbl_workspace_grant}，从不读配方授权；
 * 拿到配方权限也不会让人获得该 profile 下任何工作台的权限。
 * 配方管「装什么包」，工作台管「以什么身份运行」，两者授权各自独立。
 *
 * <p>实现是两次批量查询（工作台全量 + 当前身份命中的授权行），按工作台 id 归并成
 * 两个键集合（{@code profile_code} 与 {@code workspace_code}），常数次查询、无 N+1。
 */
@Service
@RequiredArgsConstructor
public class ProfileAccessResolver {

    private final WorkspaceMapper workspaceMapper;
    private final WorkspaceGrantMapper workspaceGrantMapper;

    public ProfileAccess resolve(OidcPrincipal principal) {
        boolean manageSuper = RecipeAcl.isGlobalManage(principal);
        boolean useSuper = RecipeAcl.isGlobalUse(principal);
        if (principal == null) {
            return ProfileAccess.none();
        }
        if (manageSuper && useSuper) {
            // 全局管理已覆盖一切，省掉后面两次查询
            return ProfileAccess.of(true, true, Set.of(), Set.of());
        }

        List<Workspace> workspaces = workspaceMapper.selectList(new QueryWrapper<>());
        if (workspaces == null || workspaces.isEmpty()) {
            return ProfileAccess.of(manageSuper, useSuper, Set.of(), Set.of());
        }
        Map<Long, Workspace> byId = workspaces.stream()
                .filter(w -> w.getId() != null)
                .collect(Collectors.toMap(Workspace::getId, w -> w, (a, b) -> a));

        List<WorkspaceGrant> grants = loadIdentityGrants(principal);
        if (grants.isEmpty()) {
            return ProfileAccess.of(manageSuper, useSuper, Set.of(), Set.of());
        }

        Set<String> manageKeys = new HashSet<>();
        Set<String> useKeys = new HashSet<>();
        for (WorkspaceGrant g : grants) {
            Workspace w = g == null ? null : byId.get(g.getWorkspaceId());
            if (w == null) {
                continue;
            }
            Set<String> target = WorkspaceGrant.PERM_MANAGE.equals(g.getPermission()) ? manageKeys : useKeys;
            addKeys(target, w);
            if (target == manageKeys) {
                // 管理隐含使用
                addKeys(useKeys, w);
            }
        }
        return ProfileAccess.of(manageSuper, useSuper, manageKeys, useKeys);
    }

    /** 一次查询取出当前身份（stable sub / 全局角色）命中的工作台授权行。 */
    private List<WorkspaceGrant> loadIdentityGrants(OidcPrincipal principal) {
        String sub = principal.stableId();
        List<String> roles = principal.roles();
        boolean hasSub = StringUtils.hasText(sub);
        boolean hasRoles = roles != null && !roles.isEmpty();
        if (!hasSub && !hasRoles) {
            return List.of();
        }
        QueryWrapper<WorkspaceGrant> qw = new QueryWrapper<>();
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
        });
        List<WorkspaceGrant> grants = workspaceGrantMapper.selectList(qw);
        return grants == null ? List.of() : grants;
    }

    private static void addKeys(Set<String> target, Workspace workspace) {
        put(target, workspace.getProfileCode());
        put(target, workspace.getWorkspaceCode());
    }

    private static void put(Set<String> target, String key) {
        if (StringUtils.hasText(key)) {
            target.add(key.trim());
        }
    }
}
