package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 站内通知（{@code tbl_notice}）：公告、审批结果、账号与权限变更、反馈回复的统一载体。
 *
 * <p>一条记录只会被一个「读者集合」看到：
 * <ul>
 *   <li>{@code target_type=ALL}：所有人（公告）；</li>
 *   <li>{@code target_type=USER}：指定 OIDC sub（管控端个人）；</li>
 *   <li>{@code target_type=CLIENT}：指定 clientId（桌面客户端，客户端可能没有账号）。</li>
 * </ul>
 * 已读状态在 {@code tbl_notice_read} 里按 (notice_id, reader) 记录，reader 是 sub 或 clientId，
 * 这样同一个人的管控端与客户端可以各自独立已读。
 */
@Data
@TableName("tbl_notice")
public class Notice {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;

    private String content;

    /** SYSTEM / COMPAT / PERMISSION / ACCOUNT / FEEDBACK / RELEASE。 */
    private String category;

    /** INFO / SUCCESS / WARN / ERROR —— 前端据此决定颜色与图标。 */
    private String level;

    /** ALL / USER / CLIENT / GROUP。 */
    private String targetType;

    /** USER 时是 OIDC sub，CLIENT 时是 clientId，GROUP 时是分组编码，ALL 时为空。 */
    private String targetKey;

    /** 发布时目标账号数：USER=1、GROUP=组内成员数、ALL=0（表示全员，按 target_type 判断）。 */
    private Integer pushUserCount;

    /** 发布时目标设备数：CLIENT=1、GROUP=组内成员登录过的设备数。 */
    private Integer pushClientCount;

    /** 管控端跳转路径，如 /compat-fixes。 */
    private String linkPath;

    /** 客户端联动动作：NONE / REFRESH_CATALOG / RETRY_INSTALL / REOPEN_APP。 */
    private String clientAction;

    /** 业务类型，便于追溯（COMPAT_FIX / FEEDBACK / USER / NOTICE）。 */
    private String bizType;

    private String bizId;

    private String publisherSub;

    private String publisherName;

    private LocalDateTime createTime;

    private LocalDateTime expireTime;
}
