package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.List;

/**
 * 租户下拉选项响应（首项固定为「全部租户」）。
 */
@Data
public class CapabilityTenantResultVO {

    private List<CapabilityTenantVO> list;
}
