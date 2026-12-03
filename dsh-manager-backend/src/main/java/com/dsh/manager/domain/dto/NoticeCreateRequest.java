package com.dsh.manager.domain.dto;

import lombok.Data;

/**
 * 发布通知请求。
 *
 * <p>{@code targetType=ALL} 时 {@code targetKey} 忽略；{@code USER} 填 OIDC sub；
 * {@code CLIENT} 填客户端 clientId。{@code expireDays<=0} 表示长期有效。
 */
@Data
public class NoticeCreateRequest {

    private String title;

    private String content;

    /** SYSTEM / COMPAT / PERMISSION / ACCOUNT / FEEDBACK / RELEASE，缺省 SYSTEM。 */
    private String category;

    /** INFO / SUCCESS / WARN / ERROR，缺省 INFO。 */
    private String level;

    /** ALL / USER / CLIENT，缺省 ALL。 */
    private String targetType;

    private String targetKey;

    private String linkPath;

    /** NONE / REFRESH_CATALOG / RETRY_INSTALL / REOPEN_APP，缺省 NONE。 */
    private String clientAction;

    /** 有效期（天）；<=0 或空表示长期。 */
    private Integer expireDays;
}
