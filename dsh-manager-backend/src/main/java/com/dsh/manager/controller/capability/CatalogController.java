package com.dsh.manager.controller.capability;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.ClientAccessContext;
import com.dsh.manager.domain.vo.CatalogVO;
import com.dsh.manager.service.auth.CallerAccessContextService;
import com.dsh.manager.service.catalog.CatalogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 插件 / 技能 / Recipe 市场目录接口（C3 收尾：真·可安装市场）。
 *
 * <p>路径前缀 {@code /api/v1/capability/catalog}，统一响应体 {@code {code,message,data}}，
 * 受 {@link com.dsh.manager.service.auth.AuthFilter} 保护（共享 Token）。
 *
 * <p>端点：
 * <ul>
 *   <li>GET /api/v1/capability/catalog/list?type=&keyword=&tag= — 上架目录列表</li>
 *   <li>GET /api/v1/capability/catalog/detail?id=&capCode= — 单条明细</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/capability/catalog")
@RequiredArgsConstructor
public class CatalogController {

    private final CatalogService catalogService;

    private final CallerAccessContextService callerAccessContext;

    @GetMapping("/list")
    public ApiResult<List<CatalogVO>> list(@RequestParam(required = false) String type,
                                           @RequestParam(required = false) String keyword,
                                           @RequestParam(required = false) String tag,
                                           @RequestParam(required = false) String clientMac,
                                           @RequestParam(required = false) String clientIp,
                                           @RequestParam(required = false) String clientUser,
                                           @RequestParam(required = false) String clientTenant,
                                           @RequestParam(required = false) String clientWorkspace) {
        ClientAccessContext ctx = clientContext(clientMac, clientIp, clientUser, clientTenant, clientWorkspace);
        return ApiResult.success(catalogService.list(type, keyword, tag, ctx));
    }

    @GetMapping("/detail")
    public ApiResult<CatalogVO> detail(@RequestParam(required = false) Long id,
                                       @RequestParam(required = false) String capCode,
                                       @RequestParam(required = false) String type,
                                       @RequestParam(required = false) String clientMac,
                                       @RequestParam(required = false) String clientIp,
                                       @RequestParam(required = false) String clientUser,
                                       @RequestParam(required = false) String clientTenant,
                                       @RequestParam(required = false) String clientWorkspace) {
        ClientAccessContext ctx = clientContext(clientMac, clientIp, clientUser, clientTenant, clientWorkspace);
        // V23 拆表后同名 capCode 可能属于不同类型；显式 type 时按表精确查询，否则插件优先+技能兜底。
        CatalogVO vo = (type == null || type.isEmpty())
                ? catalogService.detail(id, capCode, ctx)
                : catalogService.detail(type.toUpperCase(), id, capCode, ctx);
        if (vo == null) {
            return ApiResult.fail(1001, "未找到");
        }
        return ApiResult.success(vo);
    }

    /**
     * 市场目录端点始终构造 ctx（即使全空）——配置了访问条件的能力，客户端上报上下文
     * 不满足条件即视为不满足、不予展示；未配条件的能力恒可见。管理端走 /plugin/list，不受影响。
     *
     * <p>ctx 里除客户端自报维度外，还带登录身份（sub / 用户名 / 用户组 / 角色），
     * 供「指定用户组、角色或用户可用」的强判定维度使用——客户端无法伪造这几项。
     */
    private ClientAccessContext clientContext(String mac, String ip, String user, String tenant, String workspace) {
        return callerAccessContext.of(mac, ip, user, tenant, workspace);
    }
}
