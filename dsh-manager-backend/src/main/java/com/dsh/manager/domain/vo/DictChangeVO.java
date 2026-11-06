package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 一条配置变更历史（对应 tbl_dict_his 一行），供管控端「变更历史」页展示与回滚。
 */
@Data
public class DictChangeVO {

    private Long id;

    /** 产生这次变更的全局版本号；同一版本的若干行属于同一次保存。 */
    private Long version;

    /** dict_type_code。 */
    private String code;

    /** dict_type_name。 */
    private String block;

    private String oldValue;

    private String newValue;

    /** UPDATE / INSERT / DELETE / ROLLBACK。 */
    private String operation;

    private String operator;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
}
