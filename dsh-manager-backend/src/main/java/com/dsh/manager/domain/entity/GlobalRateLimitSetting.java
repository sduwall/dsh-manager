package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 全局限流兜底设置（单行配置，对应 {@code tbl_api_rate_limit_setting}，固定 {@code id=1}）。
 *
 * <p>Redis 不可用时的兜底计数器类型（DB / LOCAL）与本地兜底机器数（node-count）由此表驱动，
 * 而非写死在 yaml：管理端可经前端实时修改并落库，集群各实例经内存缓存 + 15s 轮询 + Redis
 * 广播即时感知，无需重启。yaml 中的 {@code dsh.rate-limit.fallback/node-count} 仅作为首次
 * 建表时的初始默认值（见 {@link com.dsh.manager.service.ratelimit.RateLimitSettingCache#init}）。
 */
@Data
@TableName("tbl_api_rate_limit_setting")
public class GlobalRateLimitSetting {

    /** 单行配置固定主键。 */
    @TableId(type = IdType.INPUT)
    private Long id;

    /** 兜底计数器类型：DB（数据库集中计数）/ LOCAL（进程内内存计数）。 */
    @TableField("dsh_fallback")
    private String fallback;

    /** 本地兜底(LOCAL)时的集群机器个数：单机限额 = ceil(总量 / nodeCount)。 */
    @TableField("dsh_node_count")
    private Integer nodeCount;

    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    /** 是否选择了本地内存兜底。 */
    public boolean isLocal() {
        return "LOCAL".equalsIgnoreCase(fallback);
    }
}
