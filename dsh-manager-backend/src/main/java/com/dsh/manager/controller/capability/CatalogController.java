package com.dsh.manager.controller.capability;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.vo.CatalogVO;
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

    @GetMapping("/list")
    public ApiResult<List<CatalogVO>> list(@RequestParam(required = false) String type,
                                           @RequestParam(required = false) String keyword,
                                           @RequestParam(required = false) String tag) {
        return ApiResult.success(catalogService.list(type, keyword, tag));
    }

    @GetMapping("/detail")
    public ApiResult<CatalogVO> detail(@RequestParam(required = false) Long id,
                                       @RequestParam(required = false) String capCode) {
        CatalogVO vo = catalogService.detail(id, capCode);
        if (vo == null) {
            return ApiResult.fail(1001, "未找到");
        }
        return ApiResult.success(vo);
    }
}
