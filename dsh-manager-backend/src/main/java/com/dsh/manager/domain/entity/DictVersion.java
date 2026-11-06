package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 通用配置全局版本号（tbl_dict_version）：单行表，id 固定为 1。
 *
 * <p>tbl_dict 保持既有 11 列设计，版本号外置在这里，避免改动字典表。
 * 每次写配置在同一事务内 +1；各节点定时探测这一行（O(1)）判断自己是否落后，
 * 落后才去 tbl_dict_his 拉增量，避免定时全表重载。
 */
@Data
@TableName("tbl_dict_version")
public class DictVersion {

    @TableId(type = IdType.INPUT)
    private Long id;

    @TableField("version")
    private Long version;

    @TableField("update_time")
    private LocalDateTime updateTime;
}
