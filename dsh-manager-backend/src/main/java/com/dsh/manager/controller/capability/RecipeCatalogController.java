package com.dsh.manager.controller.capability;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.vo.RecipeVO;
import com.dsh.manager.service.recipe.RecipeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 客户端配方广场只读目录接口。
 *
 * <p>路径 {@code GET /api/v1/capability/recipe/list} 刻意落在桌面端
 * {@code cloud_capability_get} 的 {@code /api/v1/capability} 白名单内，
 * 桌面端无需改 Rust 即可拉取；受 AuthFilter 默认全量鉴权保护，
 * 仅返回上架配方，按 sort_order 升序。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/capability/recipe")
@RequiredArgsConstructor
public class RecipeCatalogController {

    private final RecipeService recipeService;

    @GetMapping("/list")
    public ApiResult<List<RecipeVO>> list() {
        return ApiResult.success(recipeService.listPublished());
    }
}
