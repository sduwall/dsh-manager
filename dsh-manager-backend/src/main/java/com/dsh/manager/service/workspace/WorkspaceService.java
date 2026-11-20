package com.dsh.manager.service.workspace;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.dsh.manager.domain.dto.WorkspaceRequest;
import com.dsh.manager.domain.entity.Workspace;
import com.dsh.manager.domain.vo.WorkspaceVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.repository.WorkspaceMapper;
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
 * 工作台目录服务。
 *
 * <p>读侧分两路：{@link #listPublished()} 供客户端拉取（仅上架，按 sort_order），
 * {@link #listAll()} 供管控端维护（全状态）。写侧统一经
 * {@link AccessGuard#requireConsole(String)} 校验 workspace:manage 权限且仅管控端 client 可调用。
 *
 * <p>工作台与配方并存且职责不同：配方（tbl_recipe）描述「装哪些包」，
 * 工作台（tbl_workspace）描述「以什么身份运行」——归属哪个 profile、
 * 启用哪些插件 id、可见哪些技能。工作台共享归属 profile 的 node_modules，
 * 隔离由客户端物化时写入的 cordis patch 层兑现。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkspaceService {

    private static final int STATUS_PUBLISHED = 1;

    private final WorkspaceMapper workspaceMapper;
    private final AccessGuard accessGuard;
    private final ObjectMapper objectMapper;

    /** 客户端拉取：仅上架项，按 sort_order 升序、id 升序稳定排序。 */
    public List<WorkspaceVO> listPublished() {
        QueryWrapper<Workspace> qw = new QueryWrapper<>();
        qw.eq("status", STATUS_PUBLISHED);
        qw.orderByAsc("sort_order").orderByAsc("id");
        return workspaceMapper.selectList(qw).stream().map(WorkspaceVO::from).collect(Collectors.toList());
    }

    /** 管控端列表：全状态，按 sort_order 升序。 */
    public List<WorkspaceVO> listAll() {
        accessGuard.requireConsole(Permission.WORKSPACE_MANAGE);
        QueryWrapper<Workspace> qw = new QueryWrapper<>();
        qw.orderByAsc("sort_order").orderByAsc("id");
        return workspaceMapper.selectList(qw).stream().map(WorkspaceVO::from).collect(Collectors.toList());
    }

    /** 新增或编辑：id 为空新增，否则更新；校验唯一码与必填项。 */
    public WorkspaceVO save(WorkspaceRequest req) {
        accessGuard.requireConsole(Permission.WORKSPACE_MANAGE);
        validate(req);

        Workspace entity = new Workspace();
        entity.setWorkspaceCode(req.getWorkspaceCode().trim());
        entity.setProfileCode(req.getProfileCode().trim());
        entity.setTitleZh(req.getTitleZh());
        entity.setTitleEn(req.getTitleEn());
        entity.setDescZh(req.getDescZh() == null ? "" : req.getDescZh());
        entity.setDescEn(req.getDescEn() == null ? "" : req.getDescEn());
        entity.setPluginIdsJson(serializeList(req.getPluginIds()));
        entity.setSkillsJson(serializeList(req.getSkills()));
        entity.setSortOrder(req.getSortOrder() == null ? 0 : req.getSortOrder());
        entity.setStatus(req.getStatus() == null ? STATUS_PUBLISHED : req.getStatus());
        entity.setUpdateTime(LocalDateTime.now());

        if (req.getId() != null) {
            Workspace existing = workspaceMapper.selectById(req.getId());
            if (existing == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "工作台不存在: " + req.getId());
            }
            // 唯一码不允许改成与别的工作台冲突
            QueryWrapper<Workspace> dup = new QueryWrapper<>();
            dup.eq("workspace_code", entity.getWorkspaceCode()).ne("id", req.getId());
            if (workspaceMapper.selectCount(dup) > 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "工作台唯一码已存在: " + entity.getWorkspaceCode());
            }
            entity.setId(req.getId());
            workspaceMapper.updateById(entity);
        } else {
            QueryWrapper<Workspace> dup = new QueryWrapper<>();
            dup.eq("workspace_code", entity.getWorkspaceCode());
            if (workspaceMapper.selectCount(dup) > 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "工作台唯一码已存在: " + entity.getWorkspaceCode());
            }
            entity.setCreateTime(LocalDateTime.now());
            workspaceMapper.insert(entity);
        }
        return WorkspaceVO.from(workspaceMapper.selectById(entity.getId()));
    }

    /** 删除工作台。 */
    public void delete(Long id) {
        accessGuard.requireConsole(Permission.WORKSPACE_MANAGE);
        if (id == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工作台 id 不能为空");
        }
        workspaceMapper.deleteById(id);
    }

    private void validate(WorkspaceRequest req) {
        if (req == null || !StringUtils.hasText(req.getWorkspaceCode())
                || !StringUtils.hasText(req.getProfileCode())
                || !StringUtils.hasText(req.getTitleZh()) || !StringUtils.hasText(req.getTitleEn())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工作台唯一码、归属 profile 与中英标题均为必填");
        }
    }

    private String serializeList(List<String> values) {
        if (values == null) {
            return "[]";
        }
        List<String> clean = values.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .collect(Collectors.toList());
        try {
            return objectMapper.writeValueAsString(clean);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "序列化列表失败");
        }
    }
}
