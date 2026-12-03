package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工作台 / 配方引用的单个插件或技能（{@code tbl_profile_asset}）。
 *
 * <p>取代原先塞在 {@code tbl_workspace.plugin_ids_json}、{@code skills_json}、
 * {@code tbl_recipe.bundles_json} 里的 JSON 数组（2026-12-01 一次性迁移后旧列已删除）：
 * 一个条目一行，支持按能力反查引用（索引）、按条增删（不必整列重写）、以及几百上千条的自然扩展。
 *
 * <p>下发内容由 VO 组装成数组（工作台 pluginIds/skills、配方 plugins/skills）。
 */
@Data
@TableName("tbl_profile_asset")
public class ProfileAsset {

    /** 归属：工作台。 */
    public static final String OWNER_WORKSPACE = "WORKSPACE";
    /** 归属：profile 配方。 */
    public static final String OWNER_RECIPE = "RECIPE";

    /** 来源：从平台目录选中（可反查到 catalog 记录）。 */
    public static final String SOURCE_PICKED = "PICKED";
    /** 来源：手工输入，未命中任何目录条目。 */
    public static final String SOURCE_MANUAL = "MANUAL";

    /** 能力类型：插件表。 */
    public static final String CAP_PLUGIN = "PLUGIN";
    /** 能力类型：技能表（含 RECIPE 类型的历史数据）。 */
    public static final String CAP_SKILL = "SKILL";

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("owner_type")
    private String ownerType;

    @TableField("owner_id")
    private Long ownerId;

    /** PLUGIN / SKILL；手工输入且未命中目录时为空串，永不参与引用匹配。 */
    @TableField("cap_type")
    private String capType;

    /** 命中的目录能力码；未命中为空串。 */
    @TableField("cap_code")
    private String capCode;

    /** 命中的引用 id（插件=cordis entry id，技能=技能目录名）；未命中为空串。 */
    @TableField("entry_id")
    private String entryId;

    /**
     * 下发给客户端的原始值：
     * 工作台插件=entry id，工作台技能=技能目录名，配方=pnpm 包规格。
     */
    @TableField("spec")
    private String spec;

    /** PICKED / MANUAL。 */
    @TableField("source")
    private String source;

    /** 同一归属内的顺序（工作台白名单顺序 / 配方包顺序）。 */
    @TableField("sort_order")
    private Integer sortOrder;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;

    /** 构造一条待落库的资产行（id/时间由入库填）。 */
    public static ProfileAsset of(String ownerType, Long ownerId, String capType, String spec,
                                 String capCode, String entryId, String source, int order) {
        ProfileAsset a = new ProfileAsset();
        a.setOwnerType(ownerType);
        a.setOwnerId(ownerId);
        a.setCapType(capType);
        a.setCapCode(capCode == null ? "" : capCode);
        a.setEntryId(entryId == null ? "" : entryId);
        a.setSpec(spec);
        a.setSource(source);
        a.setSortOrder(order);
        return a;
    }
}
