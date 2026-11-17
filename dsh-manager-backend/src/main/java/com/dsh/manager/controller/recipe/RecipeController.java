package com.dsh.manager.controller.recipe;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.RecipeRequest;
import com.dsh.manager.domain.vo.RecipeVO;
import com.dsh.manager.service.recipe.RecipeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 配方广场目录维护接口（管控端）。
 *
 * <p>路径前缀 {@code /api/v1/recipe}，全部写操作及管理列表在
 * {@code RecipeService} 内经 {@code AccessGuard.requireConsole(recipe:manage)} 校验：
 * 需同时具备权限点且来自管控端 OIDC client。桌面客户端无法调用。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/recipe")
@RequiredArgsConstructor
public class RecipeController {

    private final RecipeService recipeService;

    /** 管理列表（全状态）。 */
    @GetMapping("/list")
    public ApiResult<List<RecipeVO>> list() {
        return ApiResult.success(recipeService.listAll());
    }

    @PostMapping
    public ApiResult<RecipeVO> create(@RequestBody RecipeRequest req) {
        return ApiResult.success(recipeService.save(req));
    }

    @PutMapping
    public ApiResult<RecipeVO> update(@RequestBody RecipeRequest req) {
        return ApiResult.success(recipeService.save(req));
    }

    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        recipeService.delete(id);
        return ApiResult.success();
    }
}
