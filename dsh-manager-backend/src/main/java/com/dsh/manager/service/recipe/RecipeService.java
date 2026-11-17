package com.dsh.manager.service.recipe;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.dsh.manager.domain.dto.RecipeRequest;
import com.dsh.manager.domain.entity.Recipe;
import com.dsh.manager.domain.vo.RecipeVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.repository.RecipeMapper;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.Permission;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 配方广场目录服务。
 *
 * <p>读侧分两路：{@link #listPublished()} 供客户端拉取（仅上架，按 sort_order），
 * {@link #listAll()} 供管控端维护（全状态）。写侧统一经
 * {@link AccessGuard#requireConsole(String)} 校验 recipe:manage 权限且仅管控端 client 可调用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecipeService {

    private static final int STATUS_PUBLISHED = 1;

    private final RecipeMapper recipeMapper;
    private final AccessGuard accessGuard;
    private final ObjectMapper objectMapper;

    /** 客户端拉取：仅上架项，按 sort_order 升序、id 升序稳定排序。 */
    public List<RecipeVO> listPublished() {
        QueryWrapper<Recipe> qw = new QueryWrapper<>();
        qw.eq("status", STATUS_PUBLISHED);
        qw.orderByAsc("sort_order").orderByAsc("id");
        return recipeMapper.selectList(qw).stream().map(RecipeVO::from).collect(Collectors.toList());
    }

    /** 管控端列表：全状态，按 sort_order 升序。 */
    public List<RecipeVO> listAll() {
        accessGuard.requireConsole(Permission.RECIPE_MANAGE);
        QueryWrapper<Recipe> qw = new QueryWrapper<>();
        qw.orderByAsc("sort_order").orderByAsc("id");
        return recipeMapper.selectList(qw).stream().map(RecipeVO::from).collect(Collectors.toList());
    }

    /** 新增或编辑：id 为空新增，否则更新；校验唯一码与必填项。 */
    public RecipeVO save(RecipeRequest req) {
        accessGuard.requireConsole(Permission.RECIPE_MANAGE);
        validate(req);

        Recipe entity = new Recipe();
        entity.setRecipeCode(req.getRecipeCode().trim());
        entity.setTitleZh(req.getTitleZh());
        entity.setTitleEn(req.getTitleEn());
        entity.setDescZh(req.getDescZh() == null ? "" : req.getDescZh());
        entity.setDescEn(req.getDescEn() == null ? "" : req.getDescEn());
        entity.setSuggestedProfile(req.getSuggestedProfile().trim());
        entity.setBundlesJson(serializeBundles(req.getBundles()));
        entity.setSortOrder(req.getSortOrder() == null ? 0 : req.getSortOrder());
        entity.setStatus(req.getStatus() == null ? STATUS_PUBLISHED : req.getStatus());
        entity.setUpdateTime(LocalDateTime.now());

        if (req.getId() != null) {
            Recipe existing = recipeMapper.selectById(req.getId());
            if (existing == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "配方不存在: " + req.getId());
            }
            // 唯一码不允许改成与别的配方冲突
            QueryWrapper<Recipe> dup = new QueryWrapper<>();
            dup.eq("recipe_code", entity.getRecipeCode()).ne("id", req.getId());
            if (recipeMapper.selectCount(dup) > 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "配方唯一码已存在: " + entity.getRecipeCode());
            }
            entity.setId(req.getId());
            recipeMapper.updateById(entity);
        } else {
            QueryWrapper<Recipe> dup = new QueryWrapper<>();
            dup.eq("recipe_code", entity.getRecipeCode());
            if (recipeMapper.selectCount(dup) > 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "配方唯一码已存在: " + entity.getRecipeCode());
            }
            entity.setCreateTime(LocalDateTime.now());
            recipeMapper.insert(entity);
        }
        return RecipeVO.from(recipeMapper.selectById(entity.getId()));
    }

    /** 删除配方。 */
    public void delete(Long id) {
        accessGuard.requireConsole(Permission.RECIPE_MANAGE);
        if (id == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "配方 id 不能为空");
        }
        recipeMapper.deleteById(id);
    }

    private void validate(RecipeRequest req) {
        if (req == null || !StringUtils.hasText(req.getRecipeCode())
                || !StringUtils.hasText(req.getTitleZh()) || !StringUtils.hasText(req.getTitleEn())
                || !StringUtils.hasText(req.getSuggestedProfile())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "配方唯一码、中英标题与建议 profile 均为必填");
        }
    }

    private String serializeBundles(List<String> bundles) {
        if (bundles == null) {
            return "[]";
        }
        List<String> clean = bundles.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .collect(Collectors.toList());
        try {
            return objectMapper.writeValueAsString(clean);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "序列化 bundles 失败");
        }
    }
}
