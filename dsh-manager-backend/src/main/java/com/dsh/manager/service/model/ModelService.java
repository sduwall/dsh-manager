package com.dsh.manager.service.model;

import com.dsh.manager.common.EffectivePeriodUtils;
import com.dsh.manager.domain.dto.ModelQueryCondition;
import com.dsh.manager.domain.dto.ModelSaveRequest;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.entity.ModelInfo;
import com.dsh.manager.domain.vo.ModelInfoVO;
import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.ModelInfoMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 模型管理服务：显示模型 ID ↔ 真实模型 ID 映射的增删改查。
 *
 * <p>删除为逻辑删除（{@code is_enabled=0}）；显示模型 ID 在未删除范围内唯一；
 * 创建人/更新人取管控台登录用户名（当前鉴权为共享静态 token，用户身份即配置中的登录账号）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ModelService {

    private final ModelInfoMapper modelInfoMapper;
    private final SecurityAuthProperties authProperties;

    /** 模型列表分页。 */
    public PageResult<ModelInfoVO> listModels(ModelQueryCondition cond) {
        cond.validate();
        int offset = (cond.page() - 1) * cond.size();
        List<ModelInfo> list = modelInfoMapper.selectModelPage(cond, offset, cond.size());
        long total = modelInfoMapper.countModels(cond);
        return new PageResult<>(toVOList(list), total, cond.page(), cond.size());
    }

    /** 模型详情。 */
    public ModelInfoVO getModel(Long id) {
        return toVO(requireEnabled(id));
    }

    /** 新增模型。 */
    @Transactional(rollbackFor = Exception.class)
    public ModelInfoVO createModel(ModelSaveRequest req) {
        String displayModelId = req.getDisplayModelId().trim();
        ensureDisplayModelIdUnique(displayModelId, null);

        String operator = currentOperator();
        ModelInfo entity = new ModelInfo();
        entity.setDisplayModelId(displayModelId);
        entity.setRealModelId(req.getRealModelId().trim());
        entity.setEffectivePeriods(EffectivePeriodUtils.toStorage(req.getEffectivePeriods()));
        entity.setRemark(req.getRemark());
        entity.setCreateBy(operator);
        entity.setUpdateBy(operator);
        modelInfoMapper.insertModel(entity);
        log.info("[Model] 新增模型 id={}, displayModelId={}, operator={}", entity.getId(), displayModelId, operator);
        return getModel(entity.getId());
    }

    /** 编辑模型。 */
    @Transactional(rollbackFor = Exception.class)
    public ModelInfoVO updateModel(Long id, ModelSaveRequest req) {
        requireEnabled(id);
        String displayModelId = req.getDisplayModelId().trim();
        ensureDisplayModelIdUnique(displayModelId, id);

        ModelInfo entity = new ModelInfo();
        entity.setId(id);
        entity.setDisplayModelId(displayModelId);
        entity.setRealModelId(req.getRealModelId().trim());
        entity.setEffectivePeriods(EffectivePeriodUtils.toStorage(req.getEffectivePeriods()));
        entity.setRemark(req.getRemark());
        entity.setUpdateBy(currentOperator());
        if (modelInfoMapper.updateModel(entity) == 0) {
            throw new BizException(ErrorCode.MODEL_NOT_FOUND, "模型不存在或已删除: id=" + id);
        }
        log.info("[Model] 编辑模型 id={}, displayModelId={}", id, displayModelId);
        return getModel(id);
    }

    /** 逻辑删除模型。 */
    @Transactional(rollbackFor = Exception.class)
    public void deleteModel(Long id) {
        if (modelInfoMapper.logicDeleteById(id, currentOperator()) == 0) {
            throw new BizException(ErrorCode.MODEL_NOT_FOUND, "模型不存在或已删除: id=" + id);
        }
        log.info("[Model] 逻辑删除模型 id={}", id);
    }

    /** 校验记录存在且未删除。 */
    private ModelInfo requireEnabled(Long id) {
        ModelInfo entity = modelInfoMapper.selectEnabledById(id);
        if (entity == null) {
            throw new BizException(ErrorCode.MODEL_NOT_FOUND, "模型不存在或已删除: id=" + id);
        }
        return entity;
    }

    /** 显示模型 ID 未删除范围内唯一校验。 */
    private void ensureDisplayModelIdUnique(String displayModelId, Long excludeId) {
        if (modelInfoMapper.countByDisplayModelId(displayModelId, excludeId) > 0) {
            throw new ParamValidateException("显示模型ID 已存在: " + displayModelId);
        }
    }

    /** 当前操作人：管控台登录用户名（共享 token 鉴权下即配置的登录账号）。 */
    private String currentOperator() {
        return authProperties.getUsername();
    }

    private List<ModelInfoVO> toVOList(List<ModelInfo> source) {
        List<ModelInfoVO> result = new ArrayList<>(source.size());
        for (ModelInfo entity : source) {
            result.add(toVO(entity));
        }
        return result;
    }

    private ModelInfoVO toVO(ModelInfo entity) {
        ModelInfoVO vo = new ModelInfoVO();
        vo.setId(entity.getId());
        vo.setDisplayModelId(entity.getDisplayModelId());
        vo.setRealModelId(entity.getRealModelId());
        vo.setEffectivePeriods(EffectivePeriodUtils.fromStorage(entity.getEffectivePeriods()));
        vo.setRemark(entity.getRemark());
        vo.setCreateBy(entity.getCreateBy());
        vo.setUpdateBy(entity.getUpdateBy());
        vo.setCreateTime(entity.getCreateTime());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }
}
