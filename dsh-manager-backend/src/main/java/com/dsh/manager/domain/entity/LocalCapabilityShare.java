package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 本地插件/技能的共享目标（对应 {@code tbl_local_capability_share}）。
 *
 * <p>一条记录 = 「把某个本地能力共享给某主体，在某类环境的某个实例里可用」：
 * <ul>
 *   <li>{@code subjectType}：CLIENT（按客户端标识）/ USER（sub 或用户名）/
 *       GROUP（人员分组编码）/ ROLE（IdP 角色编码）；</li>
 *   <li>{@code targetType + targetCode}：PROFILE（profile 名）或 WORKSPACE（工作台码），
 *       即「共享到 profile 还是工作台」。</li>
 * </ul>
 * 四元组唯一，重复勾选幂等。
 */
@Data
@TableName("tbl_local_capability_share")
public class LocalCapabilityShare {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("local_id")
    private Long localId;

    /** CLIENT / USER / GROUP / ROLE。 */
    @TableField("subject_type")
    private String subjectType;

    @TableField("subject_value")
    private String subjectValue;

    /** PROFILE / WORKSPACE。 */
    @TableField("target_type")
    private String targetType;

    /** profile 名或工作台码。 */
    @TableField("target_code")
    private String targetCode;

    @TableField("create_time")
    private LocalDateTime createTime;
}
