package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 通用配置行级变更历史（tbl_dict_his）：每次保存，每个真正变化的配置行写一条。
 *
 * <p>一表三用：
 * <ul>
 *   <li>完整变更历史：旧值 / 新值 / 操作 / 操作人 / 时间，可查任意配置项的全部历史；</li>
 *   <li>增量同步清单：各节点按 {@code version > 上次版本} 拉取，得到变更的 dict_type_code 集合；</li>
 *   <li>回滚依据：取指定版本各行的 old_value 写回，回滚本身再追加 ROLLBACK 记录（历史只追加不删除）。</li>
 * </ul>
 *
 * <p>operation 取值：UPDATE / INSERT / DELETE / ROLLBACK。
 */
@Data
@TableName("tbl_dict_his")
public class DictHis {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("version")
    private Long version;

    @TableField("dict_id")
    private Long dictId;

    @TableField("dict_type_code")
    private String dictTypeCode;

    @TableField("dict_type_name")
    private String dictTypeName;

    @TableField("old_value")
    private String oldValue;

    @TableField("new_value")
    private String newValue;

    @TableField("operation")
    private String operation;

    @TableField("upt_usr_id")
    private String uptUsrId;

    @TableField("upt_usr")
    private String uptUsr;

    @TableField("create_time")
    private LocalDateTime createTime;
}
