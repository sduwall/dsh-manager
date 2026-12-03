package com.dsh.oidc.store;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 菜单与角色的对应关系维护。
 *
 * <p>约定：每个菜单（叶子菜单）自动对应一个同名角色，角色编码 = {@code MENU_<菜单编码大写>}。
 * 这样「用某个菜单 + 某个角色」即可表达可见性：
 * <ul>
 *   <li>角色直接关联菜单 ⇒ 该菜单及其子树菜单对该角色可见（树状继承）；</li>
 *   <li>只关联子菜单 ⇒ 仅该子菜单可见，看不到同级其他菜单。</li>
 * </ul>
 *
 * <p>分组（parent_code 非空的父节点之上的根节点）不单独建角色：分组本身没有权限点，
 * 关联分组等价于关联其下所有叶子菜单，语义上由叶子角色覆盖。
 */
@Repository
public class MenuRoleRepository {

    /** 菜单自动创建的角色编码前缀。 */
    public static final String MENU_ROLE_PREFIX = "MENU_";

    private final JdbcTemplate jdbc;

    public MenuRoleRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 菜单对应的角色编码。菜单编码本身是小写短横线（如 feedback-conversations），
     * 角色编码要求大写字母数字下划线，故做一次规范化。
     */
    public static String roleCodeOf(String menuCode) {
        return MENU_ROLE_PREFIX + menuCode.toUpperCase().replace('-', '_');
    }

    /** 角色是否已存在。 */
    public boolean roleExists(String roleCode) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_oidc_role WHERE role_code = ?", Long.class, roleCode);
        return count != null && count > 0;
    }

    /** 幂等创建角色（已存在则不改动，避免覆盖管理员改过的名称）。 */
    public void ensureRole(String roleCode, String roleName, String description) {
        jdbc.update("INSERT IGNORE INTO tbl_oidc_role (role_code, role_name, description, is_builtin) " +
                "VALUES (?, ?, ?, 0)", roleCode, roleName, description);
    }

    /** 幂等建立角色↔菜单关联。 */
    public void ensureRoleMenu(String roleCode, String menuCode) {
        jdbc.update("INSERT IGNORE INTO tbl_oidc_role_menu (role_code, menu_code) VALUES (?, ?)",
                roleCode, menuCode);
    }

    /** 该菜单是否已绑定角色。 */
    public boolean menuHasRole(String menuCode) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_oidc_role_menu WHERE menu_code = ?", Long.class, menuCode);
        return count != null && count > 0;
    }

    /** 菜单所属角色（用于展示菜单↔角色的对应关系）。 */
    public List<String> listRoleCodesByMenu(String menuCode) {
        return jdbc.queryForList(
                "SELECT role_code FROM tbl_oidc_role_menu WHERE menu_code = ? ORDER BY role_code",
                String.class, menuCode);
    }
}
