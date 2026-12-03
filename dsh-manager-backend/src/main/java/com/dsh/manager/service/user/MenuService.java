package com.dsh.manager.service.user;

import com.dsh.manager.domain.vo.MenuPermissionVO;
import com.dsh.manager.domain.vo.MenuVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.repository.MenuMapper;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * 菜单树与「角色 ↔ 菜单」关联服务。
 *
 * <p>核心语义（树状继承，有方向）：
 * <ul>
 *   <li>角色关联父菜单 ⇒ 该角色可见父菜单及其<b>全部后代菜单</b>；</li>
 *   <li>角色只关联子菜单 ⇒ 仅可见该子菜单，<b>看不到同级其他菜单</b>。</li>
 * </ul>
 * 继承在 {@link #expandVisibleMenus} 中按物化路径展开，一次 LIKE 完成，无需递归。
 *
 * <p>菜单与角色的对应关系：每个叶子菜单自动对应一个 {@code MENU_<菜单编码>} 角色
 * （由 IdP 启动时的 {@code BootstrapRunner.ensureMenuRoles()} 幂等创建）。
 * 管理员默认关联全部菜单；与菜单无关的角色（如普通用户）关联保持为空。
 */
@Service
@RequiredArgsConstructor
public class MenuService {

    private final MenuMapper menuMapper;
    private final AccessGuard accessGuard;

    /** 个人菜单缓存：侧栏每次进页面都会拉，但角色/菜单变更很低频。 */
    private static final long CACHE_TTL_MS = 60_000;
    private final Map<String, CacheEntry> myMenuCache = new java.util.concurrent.ConcurrentHashMap<>();

    private record CacheEntry(List<MenuVO> menus, long expireAt) {
    }

    /** 角色/菜单/用户授权变更后调用：下一次请求重新计算。 */
    public void invalidateAll() {
        myMenuCache.clear();
    }

    public void invalidate(String sub) {
        if (sub != null) {
            myMenuCache.remove(sub);
        }
    }

    /** 菜单树（含每个菜单直接关联的角色）。读操作需 role:list。 */
    public List<MenuVO> listMenus() {
        accessGuard.requireConsole(Permission.ROLE_LIST);
        List<MenuVO> menus = menuMapper.listMenus();
        Map<String, List<String>> extras = new HashMap<>();
        for (MenuPermissionVO row : menuMapper.listExtraMenuPermissions()) {
            extras.computeIfAbsent(row.getMenuCode(), code -> new ArrayList<>()).add(row.getPermissionCode());
        }
        for (MenuVO menu : menus) {
            menu.setRoleCodes(menuMapper.listRoleCodesByMenu(menu.getMenuCode()));
            menu.setExtraPermissionCodes(extras.getOrDefault(menu.getMenuCode(), new ArrayList<>()));
        }
        return menus;
    }

    /** 某角色直接关联的菜单编码。 */
    public List<String> listRoleMenus(String roleCode) {
        accessGuard.requireConsole(Permission.ROLE_LIST);
        return menuMapper.listMenuCodesByRole(roleCode);
    }

    /**
     * 当前登录用户可见的菜单树（侧边栏数据源）。
     *
     * <p>可见性 = 名下所有角色可见菜单的并集（含父菜单的子树继承），
     * 再叠加权限点校验：菜单声明了 permission_code 但用户没有该权限时不下发，
     * 避免前端出现点了就 403 的死链。分组没有权限点，天然保留。
     */
    public List<MenuVO> listMyMenus() {
        OidcPrincipal principal = AuthContext.require();
        long now = System.currentTimeMillis();
        CacheEntry cached = myMenuCache.get(principal.sub());
        if (cached != null && cached.expireAt() > now) {
            return cached.menus();
        }
        List<MenuVO> all = menuMapper.listMenus();
        Map<String, MenuVO> byCode = new LinkedHashMap<>();
        for (MenuVO menu : all) {
            byCode.put(menu.getMenuCode(), menu);
        }

        Set<String> visible = new LinkedHashSet<>();
        for (String role : principal.roles()) {
            visible.addAll(expandVisibleMenus(role));
        }

        // 只直接授权了子菜单时，父分组本身不在 visible 里；仍然补一个「容器」把子项包起来，
        // 避免入口散落成一级菜单，同时又不会把同组的其他子菜单一起放出来。
        Map<String, MenuVO> shells = new LinkedHashMap<>();
        List<MenuVO> roots = new ArrayList<>();
        for (MenuVO menu : all) {
            if (!visible.contains(menu.getMenuCode())) {
                continue;
            }
            if (menu.getPermissionCode() != null && !menu.getPermissionCode().isBlank()
                    && !principal.hasPermission(menu.getPermissionCode())) {
                continue;
            }
            MenuVO parent = menu.getParentCode() == null ? null : byCode.get(menu.getParentCode());
            if (parent == null) {
                roots.add(menu);
            } else if (visible.contains(parent.getMenuCode())) {
                parent.getChildren().add(menu);
            } else {
                shells.computeIfAbsent(parent.getMenuCode(), code -> parent).getChildren().add(menu);
            }
        }
        roots.addAll(shells.values());

        Comparator<MenuVO> order = Comparator
                .comparing((MenuVO m) -> m.getSortOrder() == null ? Integer.MAX_VALUE : m.getSortOrder())
                .thenComparing(m -> m.getMenuPath() == null ? "" : m.getMenuPath());
        roots.sort(order);
        for (MenuVO root : roots) {
            root.getChildren().sort(order);
        }
        if (myMenuCache.size() > 1000) {
            myMenuCache.clear();
        }
        // 只缓存不可变快照：调用方（Controller 序列化）不得再修改返回对象。
        myMenuCache.put(principal.sub(), new CacheEntry(List.copyOf(roots), now + CACHE_TTL_MS));
        return roots;
    }

    /**
     * 覆盖式设置角色↔菜单关联。写操作需 role:manage。
     *
     * <p>只校验菜单存在性，不做隐式展开：保存的是「直接关联」，
     * 继承在计算可见菜单时展开，取消父菜单关联即可收回子菜单可见性。
     */
    @Transactional(rollbackFor = Exception.class)
    public List<String> setRoleMenus(String roleCode, List<String> menuCodes) {
        accessGuard.requireConsole(Permission.ROLE_MANAGE);
        List<String> codes = (menuCodes == null ? List.<String>of() : menuCodes)
                .stream().filter(Objects::nonNull).map(String::trim)
                .filter(s -> !s.isEmpty()).distinct().toList();
        for (String code : codes) {
            if (menuMapper.countMenu(code) == 0) {
                throw new BizException(ErrorCode.MENU_NOT_FOUND, "菜单不存在：" + code);
            }
        }
        menuMapper.deleteRoleMenus(roleCode);
        for (String code : codes) {
            menuMapper.insertRoleMenu(roleCode, code);
        }
        // 该角色的所有成员都要重新计算菜单，直接全清最省心（菜单变更本身很稀疏）。
        invalidateAll();
        return codes;
    }

    /**
     * 展开某角色可见的菜单编码集合（含继承得到的子孙菜单）。
     *
     * <p>展开规则：关联了菜单 M，则 M 及其所有以 M 的物化路径为前缀的菜单都可见。
     * 反之，只关联子菜单不会带上父菜单，也不会带上同级其他菜单。
     */
    public Set<String> expandVisibleMenus(String roleCode) {
        List<String> direct = menuMapper.listMenuCodesByRole(roleCode);
        if (direct.isEmpty()) {
            return Set.of();
        }
        List<MenuVO> menus = menuMapper.listMenus();
        Map<String, MenuVO> byCode = new LinkedHashMap<>();
        for (MenuVO menu : menus) {
            byCode.put(menu.getMenuCode(), menu);
        }
        Set<String> visible = new LinkedHashSet<>();
        for (String code : direct) {
            MenuVO menu = byCode.get(code);
            if (menu == null) {
                visible.add(code);
                continue;
            }
            visible.add(menu.getMenuCode());
            String prefix = menu.getMenuPath() + "/";
            for (MenuVO candidate : menus) {
                if (candidate.getMenuPath() != null && candidate.getMenuPath().startsWith(prefix)) {
                    visible.add(candidate.getMenuCode());
                }
            }
        }
        return visible;
    }

    /**
     * 某角色可见菜单对应的权限点集合（用于展示「该角色实际能看哪些页面」）。
     *
     * <p>分组本身没有权限点，只有叶子菜单贡献权限点，因此结果等价于「可见叶子菜单的权限点并集」。
     */
    public Set<String> expandVisiblePermissions(String roleCode) {
        Set<String> visible = expandVisibleMenus(roleCode);
        Set<String> permissions = new LinkedHashSet<>();
        for (MenuVO menu : menuMapper.listMenus()) {
            if (visible.contains(menu.getMenuCode()) && menu.getPermissionCode() != null
                    && !menu.getPermissionCode().isBlank()) {
                permissions.add(menu.getPermissionCode());
            }
        }
        return permissions;
    }

    /**
     * 按前端需要的层级结构组织菜单：根分组在前，叶子挂在其下。
     *
     * <p>用 TreeMap 按 menuPath 排序保证父先于子出现，避免同一路径下顺序抖动。
     */
    public Map<String, List<MenuVO>> groupMenusByRoot() {
        Map<String, List<MenuVO>> grouped = new TreeMap<>();
        for (MenuVO menu : menuMapper.listMenus()) {
            grouped.computeIfAbsent(menu.getParentCode() == null ? "" : menu.getParentCode(),
                    k -> new ArrayList<>()).add(menu);
        }
        return grouped;
    }
}
