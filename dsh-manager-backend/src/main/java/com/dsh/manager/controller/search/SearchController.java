package com.dsh.manager.controller.search;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.annotation.ReadOnlyApi;
import com.dsh.manager.domain.vo.SearchResultVO;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.search.GlobalSearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 全局搜索：顶栏搜索框，按模块权限裁剪结果。 */
@RestController
@RequestMapping("/api/v1/search")
@RequiredArgsConstructor
public class SearchController {

    private final GlobalSearchService searchService;

    @ReadOnlyApi
    @GetMapping
    public ApiResult<SearchResultVO> search(@RequestParam String q) {
        return ApiResult.success(searchService.search(q, AuthContext.require()));
    }
}
