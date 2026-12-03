package com.dsh.manager.controller.recipe;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.RecipeRequest;
import com.dsh.manager.domain.vo.RecipeOptionsVO;
import com.dsh.manager.domain.vo.RecipeVO;
import com.dsh.manager.service.auth.AuthContext;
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
 * <p>路径前缀 {@code /api/v1/recipe}，仅管控端 OIDC client 可调用（桌面客户端无法调用）。
 *
 * <p>权限口径：列表不再要求全局 {@code recipe:manage}，而是按配方授权过滤后返回，
 * 每条带 {@code canManage / canUse}；写操作要求对该配方有管理权——全局 {@code recipe:manage}、
 * 内置 ADMIN 角色、该配方的 MANAGE 授权行，或「该配方建议 profile 下有工作台管理权」。
 * {@code /options} 提供授权编辑器候选：与配方相关的角色（持 recipe:manage / recipe:use 或已被授过配方）
 * 与全局用户，无关角色不进入下拉。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/recipe")
@RequiredArgsConstructor
public class RecipeController {

    private final RecipeService recipeService;

    /** 管理列表：当前身份可管理或可使用的配方（全状态）。 */
    @GetMapping("/list")
    public ApiResult<List<RecipeVO>> list() {
        return ApiResult.success(recipeService.listForConsole(AuthContext.require()));
    }

    /** 授权编辑器候选：全局角色 + 全局用户。 */
    @GetMapping("/options")
    public ApiResult<RecipeOptionsVO> options() {
        return ApiResult.success(recipeService.options(AuthContext.require()));
    }

    @PostMapping
    public ApiResult<RecipeVO> create(@RequestBody RecipeRequest req) {
        return ApiResult.success(recipeService.save(req, AuthContext.require()));
    }

    @PutMapping
    public ApiResult<RecipeVO> update(@RequestBody RecipeRequest req) {
        return ApiResult.success(recipeService.save(req, AuthContext.require()));
    }

    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        recipeService.delete(id, AuthContext.require());
        return ApiResult.success();
    }
}
