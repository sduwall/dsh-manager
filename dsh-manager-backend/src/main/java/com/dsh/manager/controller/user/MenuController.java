package com.dsh.manager.controller.user;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.vo.MenuVO;
import com.dsh.manager.service.user.MenuService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 菜单树端点：供管控端展示「菜单 ↔ 角色」的对应关系，以及在角色管理里勾选菜单。
 *
 * <p>AuthFilter 默认拒绝策略下自动受保护，且仅管控端可调用，读写权限由 MenuService 判定。
 */
@RestController
@RequestMapping("/api/v1/menus")
@RequiredArgsConstructor
public class MenuController {

    private final MenuService menuService;

    /** 菜单树（含每个菜单直接关联的角色编码）。 */
    @GetMapping("/list")
    public ApiResult<List<MenuVO>> list() {
        return ApiResult.success(menuService.listMenus());
    }

    /** 当前登录用户可见的菜单树：前端侧边栏据此动态渲染，不再硬编码。 */
    @GetMapping("/mine")
    public ApiResult<List<MenuVO>> mine() {
        return ApiResult.success(menuService.listMyMenus());
    }
}
