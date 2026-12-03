package com.dsh.manager.repository;

import com.dsh.manager.domain.vo.SearchRow;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 全局搜索：每个模块一条「按关键词取前 N 条」的窄查询。
 *
 * <p>刻意不走各模块自己的 Service：搜索只需要展示用的标题/副标题，不参与业务规则；
 * 走通用 Mapper 反而更快、也不会因为某个模块加了必填参数就搜不出来。
 * 权限在 Service 层按模块判定，没权限的模块根本不会执行对应查询。
 */
public interface SearchMapper {

    @Select("SELECT sub AS id, username AS title, COALESCE(display_name, '') AS subtitle "
            + "FROM tbl_oidc_user WHERE username LIKE CONCAT('%', #{q}, '%') "
            + "OR display_name LIKE CONCAT('%', #{q}, '%') ORDER BY create_time DESC LIMIT 5")
    List<SearchRow> searchUsers(@Param("q") String q);

    @Select("SELECT cap_code AS id, cap_code AS title, MAX(version) AS subtitle "
            + "FROM tbl_plugin_package WHERE cap_code LIKE CONCAT('%', #{q}, '%') "
            + "GROUP BY cap_code ORDER BY MAX(update_time) DESC LIMIT 5")
    List<SearchRow> searchPlugins(@Param("q") String q);

    @Select("SELECT recipe_code AS id, title_zh AS title, COALESCE(desc_zh, '') AS subtitle "
            + "FROM tbl_recipe WHERE recipe_code LIKE CONCAT('%', #{q}, '%') "
            + "OR title_zh LIKE CONCAT('%', #{q}, '%') OR title_en LIKE CONCAT('%', #{q}, '%') "
            + "ORDER BY sort_order LIMIT 5")
    List<SearchRow> searchRecipes(@Param("q") String q);

    @Select("SELECT workspace_code AS id, title_zh AS title, COALESCE(profile_code, '') AS subtitle "
            + "FROM tbl_workspace WHERE workspace_code LIKE CONCAT('%', #{q}, '%') "
            + "OR title_zh LIKE CONCAT('%', #{q}, '%') OR title_en LIKE CONCAT('%', #{q}, '%') "
            + "ORDER BY sort_order LIMIT 5")
    List<SearchRow> searchWorkspaces(@Param("q") String q);

    @Select("SELECT display_model_id AS id, display_model_id AS title, "
            + "CONCAT(COALESCE(model_type, ''), ' / ', COALESCE(real_model_id, '')) AS subtitle "
            + "FROM tbl_model_info WHERE display_model_id LIKE CONCAT('%', #{q}, '%') "
            + "OR real_model_id LIKE CONCAT('%', #{q}, '%') LIMIT 5")
    List<SearchRow> searchModels(@Param("q") String q);

    @Select("SELECT CAST(id AS CHAR) AS id, CONCAT('#', id, ' ', LEFT(dsh_content, 40)) AS title, "
            + "COALESCE(user_name, '') AS subtitle FROM tbl_feedback "
            + "WHERE dsh_content LIKE CONCAT('%', #{q}, '%') ORDER BY id DESC LIMIT 5")
    List<SearchRow> searchFeedback(@Param("q") String q);

    @Select("SELECT CAST(id AS CHAR) AS id, title AS title, LEFT(content, 40) AS subtitle "
            + "FROM tbl_notice WHERE title LIKE CONCAT('%', #{q}, '%') "
            + "OR content LIKE CONCAT('%', #{q}, '%') ORDER BY id DESC LIMIT 5")
    List<SearchRow> searchNotices(@Param("q") String q);

    @Select("SELECT CAST(id AS CHAR) AS id, CONCAT(target_type, ' ', target_code) AS title, "
            + "status AS subtitle FROM tbl_compat_fix_request "
            + "WHERE target_code LIKE CONCAT('%', #{q}, '%') ORDER BY id DESC LIMIT 5")
    List<SearchRow> searchCompatFixes(@Param("q") String q);
}
