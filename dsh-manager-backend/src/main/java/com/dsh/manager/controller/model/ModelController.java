package com.dsh.manager.controller.model;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.ModelQueryCondition;
import com.dsh.manager.domain.dto.ModelSaveRequest;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.vo.ModelInfoVO;
import com.dsh.manager.service.model.ModelService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.dsh.manager.common.annotation.ReadOnlyApi;

/**
 * 模型管理接口：显示模型与真实模型的映射维护（增删改查，删除为 is_enabled 逻辑删除）。
 *
 * <p>统一使用 POST，操作类型体现在 URL 路径上（list/detail/create/update/delete）；
 * 挂在 {@code /api/v1/client/} 前缀下以复用 AuthFilter 的静态 Token 鉴权。
 */
@RestController
@RequestMapping("/api/v1/client/model")
@RequiredArgsConstructor
public class ModelController {

    private final ModelService modelService;

    /** 模型列表（默认分页 + 显示/真实模型ID 模糊筛选；传 paged=false 返回全量）。 */
    @ReadOnlyApi
    @PostMapping("/list")
    public ApiResult<PageResult<ModelInfoVO>> list(@RequestBody(required = false) ModelQueryCondition cond) {
        return ApiResult.success(modelService.listModels(cond == null ? new ModelQueryCondition() : cond));
    }

    /** 模型详情。 */
    @ReadOnlyApi
    @PostMapping("/detail/{id}")
    public ApiResult<ModelInfoVO> detail(@PathVariable Long id) {
        return ApiResult.success(modelService.getModel(id));
    }

    /** 新增模型。 */
    @PostMapping("/create")
    public ApiResult<ModelInfoVO> create(@Valid @RequestBody ModelSaveRequest req) {
        return ApiResult.success(modelService.createModel(req));
    }

    /** 编辑模型。 */
    @PostMapping("/update/{id}")
    public ApiResult<ModelInfoVO> update(@PathVariable Long id, @Valid @RequestBody ModelSaveRequest req) {
        return ApiResult.success(modelService.updateModel(id, req));
    }

    /** 逻辑删除模型。 */
    @PostMapping("/delete/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        modelService.deleteModel(id);
        return ApiResult.success();
    }
}
