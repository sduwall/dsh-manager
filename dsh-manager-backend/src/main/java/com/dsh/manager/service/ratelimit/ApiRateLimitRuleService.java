package com.dsh.manager.service.ratelimit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.domain.dto.ApiRateLimitRuleSaveRequest;
import com.dsh.manager.domain.entity.ApiRateLimitRule;
import com.dsh.manager.domain.enums.RateLimitScope;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.ApiRateLimitRuleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;

/**
 * 限流规则管理（增删改查 + 写后即时刷新集群缓存）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApiRateLimitRuleService {

    private final ApiRateLimitRuleMapper mapper;
    private final RateLimitRuleCache ruleCache;
    private final SecurityAuthProperties authProperties;

    /** 全部规则（含停用，供管理端表格展示）。 */
    public List<ApiRateLimitRule> listAll() {
        return mapper.selectList(new LambdaQueryWrapper<ApiRateLimitRule>().orderByDesc(ApiRateLimitRule::getId));
    }

    /** 新增规则并刷新缓存。 */
    public ApiRateLimitRule create(ApiRateLimitRuleSaveRequest req) {
        validate(req);
        ApiRateLimitRule entity = toEntity(req, null);
        entity.setCreateBy(currentOperator());
        entity.setUpdateBy(currentOperator());
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该路径匹配已存在");
        }
        afterChange();
        return entity;
    }

    /** 编辑规则并刷新缓存。 */
    public ApiRateLimitRule update(Long id, ApiRateLimitRuleSaveRequest req) {
        ApiRateLimitRule existing = mapper.selectById(id);
        if (existing == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "规则不存在");
        }
        validate(req);
        ApiRateLimitRule entity = toEntity(req, id);
        entity.setCreateBy(existing.getCreateBy());
        entity.setUpdateBy(currentOperator());
        try {
            mapper.updateById(entity);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该路径匹配已存在");
        }
        afterChange();
        return entity;
    }

    /** 删除规则并刷新缓存。 */
    public void delete(Long id) {
        if (mapper.selectById(id) == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "规则不存在");
        }
        mapper.deleteById(id);
        afterChange();
    }

    /** 手动刷新缓存（即时重载 + 广播）。 */
    public void refresh() {
        ruleCache.refresh();
        ruleCache.broadcastRefresh();
    }

    /** 写后：本实例立即重载 + 广播通知其他实例（无需重启）。 */
    private void afterChange() {
        ruleCache.refresh();
        ruleCache.broadcastRefresh();
        log.info("[RateLimit] 规则已变更并刷新集群缓存");
    }

    private void validate(ApiRateLimitRuleSaveRequest req) {
        boolean scopeValid = Arrays.stream(RateLimitScope.values())
                .anyMatch(s -> s.getCode().equalsIgnoreCase(req.getScope()));
        if (!scopeValid) {
            throw new ParamValidateException("限流维度非法，应为 IP/TOKEN/CLIENT/GLOBAL");
        }
        if (req.getPathPattern() == null || !req.getPathPattern().startsWith("/")) {
            throw new ParamValidateException("路径匹配必须以 / 开头");
        }
    }

    private ApiRateLimitRule toEntity(ApiRateLimitRuleSaveRequest req, Long id) {
        ApiRateLimitRule entity = new ApiRateLimitRule();
        entity.setId(id);
        entity.setName(req.getName().trim());
        entity.setPathPattern(req.getPathPattern().trim());
        entity.setScope(RateLimitScope.of(req.getScope()).getCode());
        entity.setLimitCount(req.getLimitCount());
        entity.setWindowSeconds(req.getWindowSeconds());
        entity.setEnabled(req.getEnabled() != null && req.getEnabled() ? 1 : 0);
        return entity;
    }

    private String currentOperator() {
        return authProperties.getUsername();
    }
}
