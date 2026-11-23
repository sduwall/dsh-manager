package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 插件/技能分发设置（键值表）：当前两个键 ——
 * <ul>
 *   <li>{@code plugin.source-base-url}：插件与技能共用的源 registry 基址（npm registry 风格取包），默认 npmjs.org</li>
 *   <li>{@code plugin.storage-path}：插件与技能共用的本地存储根目录，默认 ./data/plugins，
 *       内部按 PLUGIN/SKILL/RECIPE 子目录分层</li>
 * </ul>
 * 键名保留 {@code plugin.*} 前缀以兼容存量数据，不代表仅服务于插件。
 * 管控端「通用配置」不使用本表，独立存于 {@code tbl_dict}（按 dict_type_name 分块）。
 * 本表由管理端经前端实时修改并落库，服务进程经内存缓存读取，无需重启。
 */
@Data
@TableName("tbl_plugin_setting")
public class PluginSetting {

    /** 设置键（主键）。 */
    @TableId(type = IdType.INPUT)
    private String settingKey;

    /** 设置值。 */
    @TableField("setting_value")
    private String settingValue;

    /** 说明。 */
    @TableField("remark")
    private String remark;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;
}
