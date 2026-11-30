package com.dsh.manager.service.workspace;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.dsh.manager.domain.dto.WorkspaceRequest;
import com.dsh.manager.domain.entity.Workspace;
import com.dsh.manager.domain.entity.WorkspaceGrant;
import com.dsh.manager.domain.vo.RoleVO;
import com.dsh.manager.domain.vo.UserVO;
import com.dsh.manager.domain.vo.WorkspaceOptionsVO;
import com.dsh.manager.domain.vo.WorkspaceVO;
import com.dsh.manager.exception.AccessDeniedException;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.repository.RoleMapper;
import com.dsh.manager.repository.UserMapper;
import com.dsh.manager.repository.WorkspaceGrantMapper;
import com.dsh.manager.repository.WorkspaceMapper;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 工作台目录服务。
 *
 * <p>读侧两路：客户端只读上架项，管控端读全部状态但按工作台授权过滤。
 * 授权存 {@code tbl_workspace_grant} 关系表，一条授权一行：
 * <ul>
 *   <li>客户端/管控端列表先用一次查询取出当前身份（sub + roles）命中的授权行，
 *       再按 workspace_id 分组判定，全程 2 次查询、无 N+1；</li>
 *   <li>写侧在同一事务里先删该工作台旧授权行、再按请求重建，避免整列覆盖的并发丢失。</li>
 * </ul>
 * 全局 {@code workspace:manage} 仍是可见可管全部工作台的超级权限。
 *
 * <p>默认拒绝：工作台无任何授权行时，普通用户在客户端与管控端都看不到它。
 * 管理授权隐含使用授权；只有使用授权的用户在管控端只能查看。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkspaceService {

    private static final int STATUS_PUBLISHED = 1;
    private static final int MAX_USER_OPTIONS = 500;

    private final WorkspaceMapper workspaceMapper;
    private final WorkspaceGrantMapper workspaceGrantMapper;
    private final AccessGuard accessGuard;
    private final ObjectMapper objectMapper;
    private final RoleMapper roleMapper;
    private final UserMapper userMapper;
    private final WorkspaceIconService iconService;

    /** 客户端拉取（旧签名，单测与内部调用用）：仅上架项，按 sort_order 升序。 */
    public List<WorkspaceVO> listPublished() {
        return selectPublished().stream().map(WorkspaceVO::from).collect(Collectors.toList());
    }

    /** 客户端拉取：仅上架且当前用户有使用权限，按 sort_order 升序。 */
    public List<WorkspaceVO> listPublished(OidcPrincipal principal) {
        List<Workspace> published = selectPublished();
        Map<Long, List<WorkspaceGrant>> grantsByWorkspace = loadGrantsForIdentity(published, principal);
        return published.stream()
                .filter(w -> WorkspaceAcl.canUse(principal, grantsByWorkspace.get(w.getId())))
                .map(WorkspaceVO::from)
                .collect(Collectors.toList());
    }

    /** 管控端列表（旧签名，保留既有单测语义）：全状态，要求全局管理权限。 */
    public List<WorkspaceVO> listAll() {
        accessGuard.requireConsole(Permission.WORKSPACE_MANAGE);
        return selectAll().stream().map(WorkspaceVO::from).collect(Collectors.toList());
    }

    /** 管控端列表：按工作台授权过滤，并回传 canManage / canUse 与 4 组授权供 UI 控制。 */
    public List<WorkspaceVO> listForConsole(OidcPrincipal principal) {
        requireConsole(principal);
        List<Workspace> all = selectAll();
        // 一次查当前身份命中的授权行，按工作台分组（无 N+1）。
        Map<Long, List<WorkspaceGrant>> visibleGrants = loadGrantsForIdentity(all, principal);
        List<Workspace> visible = all.stream()
                .filter(w -> WorkspaceAcl.canManage(principal, visibleGrants.get(w.getId()))
                        || WorkspaceAcl.canUse(principal, visibleGrants.get(w.getId())))
                .collect(Collectors.toList());
        if (visible.isEmpty()) {
            return Collections.emptyList();
        }
        // 可见工作台的全部授权行再查一次，用于 4 组编辑回显；仍是一次批量查询。
        Map<Long, List<WorkspaceGrant>> allGrants = loadAllGrants(visible);
        return visible.stream().map(w -> {
            WorkspaceVO vo = WorkspaceVO.from(w);
            List<WorkspaceGrant> grants = allGrants.getOrDefault(w.getId(), Collections.emptyList());
            vo.applyGrants(grants);
            vo.setCanManage(WorkspaceAcl.canManage(principal, grants));
            vo.setCanUse(WorkspaceAcl.canUse(principal, grants));
            return vo;
        }).collect(Collectors.toList());
    }

    /** 授权编辑器候选：角色 + 用户。任何管控端登录用户都可读取。 */
    public WorkspaceOptionsVO options(OidcPrincipal principal) {
        requireConsole(principal);
        WorkspaceOptionsVO options = new WorkspaceOptionsVO();
        options.setRoles(roleMapper.listRoles().stream()
                .map(RoleVO::getRoleCode)
                .filter(StringUtils::hasText)
                .distinct()
                .collect(Collectors.toList()));
        options.setUsers(userMapper.selectPage("", "", -1, 0, MAX_USER_OPTIONS).stream()
                .map(u -> {
                    WorkspaceOptionsVO.UserOption option = new WorkspaceOptionsVO.UserOption();
                    option.setSub(u.getSub());
                    option.setUsername(u.getUsername());
                    option.setDisplayName(u.getDisplayName());
                    return option;
                })
                .filter(u -> StringUtils.hasText(u.getSub()))
                .collect(Collectors.toList()));
        return options;
    }

    /** 上传图标：返回 64x64 PNG 的 base64，由 save 接口落库。 */
    public String uploadIcon(OidcPrincipal principal, MultipartFile file) {
        requireConsole(principal);
        if (!canGrant(principal)) {
            throw new AccessDeniedException("没有工作台管理权限，无法上传图标");
        }
        return iconService.normalize(file);
    }

    /** 新增或编辑（旧签名，保留既有单测语义）。 */
    @Transactional(rollbackFor = Exception.class)
    public WorkspaceVO save(WorkspaceRequest req) {
        OidcPrincipal principal = legacyPrincipal(accessGuard.requireConsole(Permission.WORKSPACE_MANAGE));
        return saveInternal(req, principal);
    }

    /** 新增或编辑：按目标工作台授权判定管理权；授权行在同一事务内重建。 */
    @Transactional(rollbackFor = Exception.class)
    public WorkspaceVO save(WorkspaceRequest req, OidcPrincipal principal) {
        requireConsole(principal);
        return saveInternal(req, principal);
    }

    private WorkspaceVO saveInternal(WorkspaceRequest req, OidcPrincipal principal) {
        validate(req);
        Workspace existing = req.getId() == null ? null : workspaceMapper.selectById(req.getId());
        if (req.getId() != null && existing == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工作台不存在: " + req.getId());
        }
        if (existing != null) {
            requireManage(existing, principal);
        } else if (!canGrant(principal) && !requestGrantsCreator(req, principal)) {
            throw new AccessDeniedException("没有工作台管理权限，无法新增");
        }

        Workspace entity = new Workspace();
        entity.setWorkspaceCode(req.getWorkspaceCode().trim());
        entity.setProfileCode(req.getProfileCode().trim());
        entity.setTitleZh(req.getTitleZh());
        entity.setTitleEn(req.getTitleEn());
        entity.setDescZh(req.getDescZh() == null ? "" : req.getDescZh());
        entity.setDescEn(req.getDescEn() == null ? "" : req.getDescEn());
        entity.setIconBase64(req.getIconBase64() == null ? "" : req.getIconBase64());
        entity.setPluginIdsJson(serializeList(req.getPluginIds()));
        entity.setSkillsJson(serializeList(req.getSkills()));
        entity.setSortOrder(req.getSortOrder() == null ? 0 : req.getSortOrder());
        entity.setStatus(req.getStatus() == null ? STATUS_PUBLISHED : req.getStatus());
        entity.setUpdateTime(LocalDateTime.now());

        QueryWrapper<Workspace> dup = new QueryWrapper<>();
        dup.eq("workspace_code", entity.getWorkspaceCode());
        if (req.getId() != null) {
            dup.ne("id", req.getId());
        }
        if (workspaceMapper.selectCount(dup) > 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工作台唯一码已存在: " + entity.getWorkspaceCode());
        }

        if (req.getId() != null) {
            entity.setId(req.getId());
            if (!StringUtils.hasText(entity.getWorkspaceCode())) {
                entity.setWorkspaceCode(existing.getWorkspaceCode());
            }
            workspaceMapper.updateById(entity);
        } else {
            entity.setCreateTime(LocalDateTime.now());
            workspaceMapper.insert(entity);
        }
        // 授权行随工作台主体同事务重建：先删后插，避免并发整列覆盖。
        replaceGrants(entity.getId(), req);
        WorkspaceVO vo = WorkspaceVO.from(entity);
        vo.applyGrants(loadGrantsByWorkspaceId(entity.getId()));
        return vo;
    }

    /** 删除（旧签名，保留既有单测语义）。 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        OidcPrincipal principal = legacyPrincipal(accessGuard.requireConsole(Permission.WORKSPACE_MANAGE));
        deleteInternal(id, principal);
    }

    /** 删除：必须有该工作台管理权；主体与授权行同事务删除。 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, OidcPrincipal principal) {
        requireConsole(principal);
        deleteInternal(id, principal);
    }

    private void deleteInternal(Long id, OidcPrincipal principal) {
        if (id == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工作台 id 不能为空");
        }
        Workspace existing = workspaceMapper.selectById(id);
        if (existing == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工作台不存在: " + id);
        }
        requireManage(existing, principal);
        workspaceGrantMapper.delete(grantQuery().eq("workspace_id", id));
        workspaceMapper.deleteById(id);
    }

    private List<Workspace> selectPublished() {
        QueryWrapper<Workspace> qw = new QueryWrapper<>();
        qw.eq("status", STATUS_PUBLISHED);
        qw.orderByAsc("sort_order").orderByAsc("id");
        return workspaceMapper.selectList(qw);
    }

    private List<Workspace> selectAll() {
        QueryWrapper<Workspace> qw = new QueryWrapper<>();
        qw.orderByAsc("sort_order").orderByAsc("id");
        return workspaceMapper.selectList(qw);
    }

    /**
     * 一次查询取出当前身份（stable sub 或其任一角色）命中的授权行，按 workspace_id 分组。
     *
     * <p>客户端与管控端列表共用：查询条件用 OR 拼 sub / roles 两组，命中 idx_lookup，
     * 不随工作台数量放大查询次数。全局管理员无授权行也照常返回（判定由 WorkspaceAcl 兜底）。
     */
    private Map<Long, List<WorkspaceGrant>> loadGrantsForIdentity(List<Workspace> workspaces,
                                                                   OidcPrincipal principal) {
        if (workspaces.isEmpty()) {
            return Collections.emptyMap();
        }
        if (principal == null) {
            return Collections.emptyMap();
        }
        String sub = principal.stableId();
        List<String> roles = principal.roles();
        boolean hasSub = StringUtils.hasText(sub);
        boolean hasRoles = roles != null && !roles.isEmpty();
        if (!hasSub && !hasRoles) {
            return Collections.emptyMap();
        }
        QueryWrapper<WorkspaceGrant> qw = grantQuery().in("workspace_id",
                workspaces.stream().map(Workspace::getId).collect(Collectors.toList()));
        qw.and(w -> {
            if (hasSub) {
                w.eq("principal_type", WorkspaceGrant.TYPE_USER).eq("principal_id", sub);
            }
            if (hasRoles) {
                if (hasSub) {
                    w.or();
                }
                w.eq("principal_type", WorkspaceGrant.TYPE_ROLE).in("principal_id", roles);
            }
        });
        return groupByWorkspace(workspaceGrantMapper.selectList(qw));
    }

    /** 取单个工作台的全部授权行，用于保存后回显。 */
    private List<WorkspaceGrant> loadGrantsByWorkspaceId(Long workspaceId) {
        if (workspaceId == null) {
            return Collections.emptyList();
        }
        List<WorkspaceGrant> grants = workspaceGrantMapper.selectList(
                grantQuery().eq("workspace_id", workspaceId));
        return grants == null ? Collections.emptyList() : grants;
    }

    /** 批量取给定工作台的全部授权行，用于管控端编辑回显。 */
    private Map<Long, List<WorkspaceGrant>> loadAllGrants(List<Workspace> workspaces) {
        if (workspaces.isEmpty()) {
            return Collections.emptyMap();
        }
        QueryWrapper<WorkspaceGrant> qw = grantQuery().in("workspace_id",
                workspaces.stream().map(Workspace::getId).collect(Collectors.toList()));
        return groupByWorkspace(workspaceGrantMapper.selectList(qw));
    }

    private Map<Long, List<WorkspaceGrant>> groupByWorkspace(List<WorkspaceGrant> grants) {
        if (grants == null || grants.isEmpty()) {
            return Collections.emptyMap();
        }
        return grants.stream().collect(Collectors.groupingBy(
                WorkspaceGrant::getWorkspaceId,
                Collectors.toList()));
    }

    private QueryWrapper<WorkspaceGrant> grantQuery() {
        return new QueryWrapper<>();
    }

    /** 删除旧授权行后按请求重建 4 组授权（去重、去空白）。 */
    private void replaceGrants(Long workspaceId, WorkspaceRequest req) {
        workspaceGrantMapper.delete(grantQuery().eq("workspace_id", workspaceId));
        LocalDateTime now = LocalDateTime.now();
        addGrants(workspaceId, WorkspaceGrant.TYPE_ROLE, WorkspaceGrant.PERM_MANAGE, req.getManageRoles(), now);
        addGrants(workspaceId, WorkspaceGrant.TYPE_ROLE, WorkspaceGrant.PERM_USE, req.getUseRoles(), now);
        addGrants(workspaceId, WorkspaceGrant.TYPE_USER, WorkspaceGrant.PERM_MANAGE, req.getManageUsers(), now);
        addGrants(workspaceId, WorkspaceGrant.TYPE_USER, WorkspaceGrant.PERM_USE, req.getUseUsers(), now);
    }

    private void addGrants(Long workspaceId, String type, String permission,
                           List<String> principals, LocalDateTime now) {
        if (principals == null || principals.isEmpty()) {
            return;
        }
        principals.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .forEach(id -> {
                    WorkspaceGrant grant = new WorkspaceGrant();
                    grant.setWorkspaceId(workspaceId);
                    grant.setPrincipalType(type);
                    grant.setPrincipalId(id);
                    grant.setPermission(permission);
                    grant.setCreateTime(now);
                    workspaceGrantMapper.insert(grant);
                });
    }

    /** 旧签名调用点已由 accessGuard.requireConsole 校验；单测 mock 返回 null 时补一个管理员身份。 */
    private OidcPrincipal legacyPrincipal(OidcPrincipal principal) {
        if (principal != null) {
            return principal;
        }
        return new OidcPrincipal("system", "system", "system", "", "console", "", 0L,
                List.of(), List.of(Permission.WORKSPACE_MANAGE));
    }

    private void requireConsole(OidcPrincipal principal) {
        if (!accessGuard.isConsoleClient(principal)) {
            throw new AccessDeniedException("该接口仅允许管控端调用");
        }
    }

    /** 管理权判定需要该工作台的授权行；按 (workspace_id, 当前身份) 精确查一次。 */
    private void requireManage(Workspace workspace, OidcPrincipal principal) {
        if (WorkspaceAcl.isSuperAdmin(principal)) {
            return;
        }
        String sub = principal == null ? "" : principal.stableId();
        List<String> roles = principal == null ? List.of() : principal.roles();
        QueryWrapper<WorkspaceGrant> qw = grantQuery().eq("workspace_id", workspace.getId()).and(w -> {
            if (StringUtils.hasText(sub)) {
                w.eq("principal_type", WorkspaceGrant.TYPE_USER).eq("principal_id", sub);
            }
            if (roles != null && !roles.isEmpty()) {
                if (StringUtils.hasText(sub)) {
                    w.or();
                }
                w.eq("principal_type", WorkspaceGrant.TYPE_ROLE).in("principal_id", roles);
            }
        });
        List<WorkspaceGrant> grants = workspaceGrantMapper.selectList(qw);
        if (!WorkspaceAcl.canManage(principal, grants)) {
            throw new AccessDeniedException("没有该工作台的管理权限");
        }
    }

    /** 全局管理权限、用户/角色管理权限，或已能管理任意工作台。 */
    private boolean canGrant(OidcPrincipal principal) {
        if (principal.hasPermission(Permission.WORKSPACE_MANAGE)
                || principal.hasPermission(Permission.USER_LIST)
                || principal.hasPermission(Permission.ROLE_LIST)) {
            return true;
        }
        // 只需判断是否存在任一「命中当前身份的管理授权行」，一次查询、命中即返回。
        String sub = principal.stableId();
        List<String> roles = principal.roles();
        QueryWrapper<WorkspaceGrant> qw = grantQuery().eq("permission", WorkspaceGrant.PERM_MANAGE).and(w -> {
            if (StringUtils.hasText(sub)) {
                w.eq("principal_type", WorkspaceGrant.TYPE_USER).eq("principal_id", sub);
            }
            if (roles != null && !roles.isEmpty()) {
                if (StringUtils.hasText(sub)) {
                    w.or();
                }
                w.eq("principal_type", WorkspaceGrant.TYPE_ROLE).in("principal_id", roles);
            }
        });
        return workspaceGrantMapper.selectCount(qw) > 0;
    }

    /** 新建工作台时，若请求把创建者本人列为管理角色/用户，也允许提交。 */
    private boolean requestGrantsCreator(WorkspaceRequest req, OidcPrincipal principal) {
        boolean roleHit = req.getManageRoles() != null && req.getManageRoles().stream()
                .anyMatch(role -> principal.roles().stream().anyMatch(role::equals));
        boolean userHit = req.getManageUsers() != null
                && req.getManageUsers().contains(principal.stableId());
        return roleHit || userHit;
    }

    private void validate(WorkspaceRequest req) {
        if (req == null || !StringUtils.hasText(req.getWorkspaceCode())
                || !StringUtils.hasText(req.getProfileCode())
                || !StringUtils.hasText(req.getTitleZh()) || !StringUtils.hasText(req.getTitleEn())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工作台唯一码、归属 profile 与中英标题均为必填");
        }
        if (req.getIconBase64() != null && req.getIconBase64().length() > 32 * 1024) {
            throw new BizException(ErrorCode.PARAM_INVALID, "图标 base64 过大，请通过上传接口重新生成");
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
