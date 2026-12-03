package com.dsh.manager.domain.dto;

import lombok.Data;

import java.util.List;

/** 用户批量启停请求（用户列表勾选多行后一次提交）。 */
@Data
public class BatchUserStatusRequest {

    private List<String> subs;

    /** true=启用，false=停用。 */
    private Boolean enabled;
}
