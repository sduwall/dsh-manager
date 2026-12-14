package com.dsh.manager.controller.plugin;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.LocalCapabilityShareRequest;
import com.dsh.manager.domain.vo.LocalCapabilityVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.local.LocalCapabilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管控端「本地插件/技能」管理接口。
 *
 * <p>路径前缀 {@code /api/v1/local-capability}，全部要求 {@code plugin:manage}：
 * 本地能力是用户私有物，能看全量与改共享的只能是管理员。
 *
 * <p>共享编辑器候选（客户端/用户/分组/角色、profile/工作台）由既有接口提供：
 * 用户 {@code /api/v1/user/list}、分组 {@code /api/v1/user-group/list}、
 * profile 与工作台见客户端上报的 options；这里不重复造列表接口。
 */
@RestController
@RequestMapping("/api/v1/local-capability")
@RequiredArgsConstructor
public class LocalCapabilityAdminController {

    private final LocalCapabilityService service;

    @GetMapping("/list")
    public ApiResult<List<LocalCapabilityVO>> list(@RequestParam(required = false) String capType,
                                                   @RequestParam(required = false) String keyword) {
        requireManage();
        return ApiResult.success(service.listForConsole(capType, keyword));
    }

    /** 整体替换共享目标；传空数组等于收回全部共享。 */
    @PutMapping("/{capUid}/share")
    public ApiResult<LocalCapabilityVO> share(@PathVariable String capUid,
                                              @RequestBody LocalCapabilityShareRequest request) {
        requireManage();
        return ApiResult.success(service.replaceShares(capUid, request));
    }

    @DeleteMapping("/{capUid}")
    public ApiResult<Void> delete(@PathVariable String capUid) {
        requireManage();
        service.delete(capUid, AuthContext.current(), true);
        return ApiResult.success();
    }

    private void requireManage() {
        OidcPrincipal principal = AuthContext.require();
        if (!principal.hasPermission(Permission.PLUGIN_MANAGE)) {
            throw new BizException(ErrorCode.FORBIDDEN, "需要 plugin:manage 权限");
        }
    }
}
