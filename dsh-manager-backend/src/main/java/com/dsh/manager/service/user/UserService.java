package com.dsh.manager.service.user;

import com.dsh.manager.common.PasswordHash;
import com.dsh.manager.domain.dto.BatchUserRolesRequest;
import com.dsh.manager.domain.dto.BatchUserStatusRequest;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.dto.UserQueryCondition;
import com.dsh.manager.domain.dto.UserRegisterRequest;
import com.dsh.manager.domain.dto.UserRoleGrantRequest;
import com.dsh.manager.domain.dto.UserUpdateRequest;
import com.dsh.manager.domain.vo.UserRoleGrantVO;
import com.dsh.manager.domain.vo.UserVO;
import com.dsh.manager.exception.AccessDeniedException;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.UserMapper;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.notice.NoticeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.GeneralSecurityException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 用户管理服务：注册、查询、更新、删除，全部按 <b>权限点</b> 授权。
 *
 * <p>权限矩阵（权限来自 access_token 的 permissions claim，角色只是权限的分组方式）：
 * <pre>
 *   注册            匿名可调用；已登录调用方需 user:register
 *   查看自己        user:read:self（或 user:read:any）——任意端可用
 *   更新自己        user:update:self，且禁止改角色/启停——任意端可用
 *   查询所有用户    user:list        + 管控端 client
 *   查询其他用户    user:read:any    + 管控端 client
 *   更新其他用户    user:update:any  + 管控端 client（含分配角色、启停账号）
 *   删除用户        user:delete      + 管控端 client，且禁止删自己 / 删最后一个管理员
 *   角色下拉        user:list 或 user:update:any + 管控端 client
 * </pre>
 *
 * <p>「管控端 client」指 token 的 {@code client_id} 在
 * {@code security.auth.console-client-ids} 中。桌面客户端（wall-harness-desk）没有管理员概念：
 * 只能查看/更新自己，即使被误授予管理权限也无法列出或查询其他用户。
 *
 * <p>内置 ADMIN 角色默认被授予全部权限，但代码里<b>不</b>判断角色名；
 * 把某个权限授予别的角色、或从 ADMIN 收回，都只改 IdP 侧的关联表即可生效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserMapper userMapper;
    private final AccessGuard accessGuard;
    private final NoticeService noticeService;
    private final MenuService menuService;

    /** 管控端可分配的角色列表（列表页/编辑弹窗下拉用）；桌面客户端不开放。 */
    public List<String> listAssignableRoles() {
        if (!accessGuard.isConsoleClient()) {
            throw new AccessDeniedException("该接口仅允许管控端调用");
        }
        OidcPrincipal principal = AuthContext.require();
        if (!principal.hasPermission(Permission.USER_LIST)
                && !principal.hasPermission(Permission.USER_UPDATE_ANY)) {
            throw new AccessDeniedException("缺少权限：" + Permission.USER_LIST);
        }
        return userMapper.listRoleCodes();
    }

    /**
     * 自助注册：匿名可用（等价于被授予公开的 user:register），恒授予 USER 角色，
     * 不允许请求体指定角色，避免越权提权。
     */
    @Transactional(rollbackFor = Exception.class)
    public UserVO register(UserRegisterRequest req) {
        OidcPrincipal principal = AuthContext.current();
        if (principal != null && !principal.hasPermission(Permission.USER_REGISTER)) {
            throw new AccessDeniedException("缺少权限：" + Permission.USER_REGISTER);
        }
        String username = req.getUsername().trim();
        if (userMapper.countByUsername(username) > 0) {
            throw new BizException(ErrorCode.USERNAME_EXISTS, "登录名已被占用：" + username);
        }
        String hash = hashPassword(req.getPassword());
        String sub = "u-" + UUID.randomUUID();
        try {
            userMapper.insertUser(sub, username, hash,
                    blankToNull(req.getDisplayName()), blankToNull(req.getEmail()), 1);
        } catch (DuplicateKeyException e) {
            // 并发注册由 uk_oidc_username 仲裁，转成业务冲突码而不是 50001。
            throw new BizException(ErrorCode.USERNAME_EXISTS, "登录名已被占用：" + username);
        }
        userMapper.insertUserRole(sub, Permission.ROLE_USER, null);
        log.info("[User] 自助注册成功 sub={}, username={}", sub, username);
        return enrich(userMapper.selectBySub(sub));
    }

    /** 所有用户列表：仅管控端 + user:list。桌面客户端一律拒绝。 */
    public PageResult<UserVO> list(UserQueryCondition cond) {
        accessGuard.requireConsole(Permission.USER_LIST);
        cond.validate();
        int offset = (cond.page() - 1) * cond.size();
        String keyword = cond.normalizedKeyword();
        String roleCode = cond.normalizedRoleCode();
        int enabled = cond.enabledFilter();
        String grantStatus = cond.normalizedGrantStatus();
        List<UserVO> rows = userMapper.selectPage(keyword, roleCode, enabled, grantStatus, offset, cond.size());
        long total = userMapper.countPage(keyword, roleCode, enabled, grantStatus);
        // 列表 SQL 已用 GROUP_CONCAT 一次带出角色，避免 N+1；权限点只在详情/me 返回。
        rows.forEach(this::fillRolesFromCsv);
        // 批量补到期明细，并用「未过期角色」覆盖 CSV：过期角色只在 roleGrants 中标记展示。
        fillGrantsForPage(rows);
        return new PageResult<>(rows, total, cond.page(), cond.size());
    }

    /** 当前登录用户自己的资料（含完整权限点，前端据此渲染菜单/按钮）。 */
    public UserVO me() {
        OidcPrincipal principal = accessGuard.require(Permission.USER_READ_SELF);
        return enrich(requireUser(principal.sub()));
    }

    /**
     * 查询指定用户：查自己只需 user:read:self（任意端，桌面客户端展示个人信息走这里）；
     * 查别人必须 user:read:any <b>且</b> token 来自管控端。
     */
    public UserVO detail(String sub) {
        OidcPrincipal principal = AuthContext.require();
        boolean self = Objects.equals(principal.sub(), sub);
        if (!self) {
            accessGuard.requireConsole(Permission.USER_READ_ANY);
        } else if (!principal.hasPermission(Permission.USER_READ_SELF)
                && !principal.hasPermission(Permission.USER_READ_ANY)) {
            throw new AccessDeniedException("缺少权限：" + Permission.USER_READ_SELF);
        }
        return enrich(requireUser(sub));
    }

    /**
     * 更新用户：任意端可改自己（user:update:self，且不能提权）；
     * 管理他人需管控端 + user:update:any。管理权限只在管控端 token 上生效，
     * 桌面客户端即便被误授予 user:update:any 也不能改别人或改自己的角色/启停。
     */
    @Transactional(rollbackFor = Exception.class)
    public UserVO update(String sub, UserUpdateRequest req) {
        OidcPrincipal principal = AuthContext.require();
        boolean self = Objects.equals(principal.sub(), sub);
        boolean manageAny = accessGuard.isConsoleClient(principal)
                && principal.hasPermission(Permission.USER_UPDATE_ANY);
        if (!self && !manageAny) {
            throw new AccessDeniedException("缺少权限：" + Permission.USER_UPDATE_ANY);
        }
        if (!manageAny && !principal.hasPermission(Permission.USER_UPDATE_SELF)) {
            throw new AccessDeniedException("缺少权限：" + Permission.USER_UPDATE_SELF);
        }
        boolean roleChangeRequested = req.getRoleCodes() != null || req.getRoleGrants() != null;
        if (!manageAny && (roleChangeRequested || req.getEnabled() != null)) {
            throw new AccessDeniedException("无权修改角色或启停状态");
        }

        UserVO current = requireUser(sub);
        // roleGrants 优先（含每个角色的到期时间）；旧 roleCodes 仅作兼容入口，按永久授权处理。
        List<UserRoleGrantRequest> targetGrants = null;
        if (req.getRoleGrants() != null) {
            targetGrants = normalizeGrants(req.getRoleGrants());
        } else if (req.getRoleCodes() != null) {
            targetGrants = req.getRoleCodes().stream()
                    .filter(Objects::nonNull).map(String::trim).filter(s -> !s.isEmpty())
                    .distinct()
                    .map(code -> {
                        UserRoleGrantRequest g = new UserRoleGrantRequest();
                        g.setRoleCode(code);
                        return g;
                    })
                    .toList();
            for (UserRoleGrantRequest g : targetGrants) {
                if (userMapper.countRole(g.getRoleCode()) == 0) {
                    throw new ParamValidateException("未知角色编码：" + g.getRoleCode());
                }
            }
        }
        // 最后管理员保护只看「提交后仍有效」的 ADMIN：已过期的管理员不参与兜底计数。
        List<String> rolesAfter = targetGrants == null
                ? userMapper.listRolesBySub(sub)
                : targetGrants.stream()
                        .filter(g -> isActive(g.getExpireTime()))
                        .map(UserRoleGrantRequest::getRoleCode)
                        .toList();
        boolean enabledAfter = req.getEnabled() != null
                ? req.getEnabled() : Boolean.TRUE.equals(current.getEnabled());
        ensureNotLastAdmin(sub, rolesAfter.contains(Permission.ROLE_ADMIN), enabledAfter);

        String passwordHash = (req.getPassword() == null || req.getPassword().isBlank())
                ? userMapper.selectPasswordHash(sub) : hashPassword(req.getPassword());
        String displayName = req.getDisplayName() != null ? req.getDisplayName() : current.getDisplayName();
        String email = req.getEmail() != null ? req.getEmail() : current.getEmail();
        userMapper.updateUser(sub, displayName, email, passwordHash, enabledAfter ? 1 : 0);

        if (targetGrants != null) {
            userMapper.deleteUserRoles(sub);
            for (UserRoleGrantRequest grant : targetGrants) {
                userMapper.insertUserRole(sub, grant.getRoleCode(), grant.getExpireTime());
            }
            // 角色变了，菜单可见性要立刻重算；否则最长 60s 内还会看到旧侧栏。
            menuService.invalidate(sub);
        }
        log.info("[User] 更新用户 sub={}, operator={}, rolesChanged={}", sub,
                principal.operatorName(), roleChangeRequested);

        // 定向通知：被停用 / 角色或菜单被调整的人必须知道，否则只会以为自己「坏了」。
        if (Boolean.TRUE.equals(current.getEnabled()) && !enabledAfter) {
            noticeService.notifyUser(sub, "账号已被停用",
                    "你的账号已被 " + principal.operatorName() + " 停用，如需恢复请联系管理员。",
                    "ACCOUNT", "WARN", "");
        } else if (roleChangeRequested) {
            noticeService.notifyUser(sub, "你的角色已调整",
                    "角色已由 " + principal.operatorName() + " 调整，菜单与权限会在下次刷新页面后生效。",
                    "PERMISSION", "INFO", "/profile");
        }
        return enrich(userMapper.selectBySub(sub));
    }

    /**
     * 批量启用/停用：逐个走 {@link #update}，因此「最后一个管理员保护」「不能停自己」
     * 这些约束天然复用，不需要在批量入口再写一遍。
     *
     * @return 实际处理的用户数（跳过自己）
     */
    @Transactional(rollbackFor = Exception.class)
    public int batchSetEnabled(BatchUserStatusRequest req) {
        OidcPrincipal principal = accessGuard.requireConsole(Permission.USER_UPDATE_ANY);
        if (req == null || req.getSubs() == null || req.getSubs().isEmpty()) {
            throw new ParamValidateException("请先选择用户");
        }
        if (req.getEnabled() == null) {
            throw new ParamValidateException("enabled 不能为空");
        }
        List<String> subs = req.getSubs().stream().filter(Objects::nonNull)
                .map(String::trim).filter(s -> !s.isEmpty()).distinct().toList();
        int done = 0;
        for (String sub : subs) {
            if (Objects.equals(sub, principal.sub())) {
                // 允许「批量停用」时把自己排除，避免一次点击把自己锁在门外。
                continue;
            }
            UserUpdateRequest update = new UserUpdateRequest();
            update.setEnabled(req.getEnabled());
            update(sub, update);
            done++;
        }
        log.info("[User] 批量{}用户 {} 人，operator={}", Boolean.TRUE.equals(req.getEnabled()) ? "启用" : "停用",
                done, principal.operatorName());
        return done;
    }

    /**
     * 批量追加角色：在每个人现有角色上做并集，不会清掉原有角色（含 MENU_* 菜单角色）。
     *
     * @return 实际处理的用户数
     */
    @Transactional(rollbackFor = Exception.class)
    public int batchGrantRoles(BatchUserRolesRequest req) {
        OidcPrincipal principal = accessGuard.requireConsole(Permission.USER_UPDATE_ANY);
        if (req == null || req.getSubs() == null || req.getSubs().isEmpty()) {
            throw new ParamValidateException("请先选择用户");
        }
        List<String> newRoles = (req.getRoles() == null ? List.<String>of() : req.getRoles())
                .stream().filter(Objects::nonNull).map(String::trim).filter(s -> !s.isEmpty())
                .distinct().toList();
        if (newRoles.isEmpty()) {
            throw new ParamValidateException("请先选择要授予的角色");
        }
        for (String code : newRoles) {
            if (userMapper.countRole(code) == 0) {
                throw new ParamValidateException("未知角色编码：" + code);
            }
        }
        int done = 0;
        for (String sub : req.getSubs().stream().filter(Objects::nonNull)
                .map(String::trim).filter(s -> !s.isEmpty()).distinct().toList()) {
            // 保留每个现有角色（含 MENU_* 与已过期角色）的原到期时间；
            // 仅对本次新授予的角色使用批量统一到期时间，已存在角色不覆盖、不自动续期。
            Map<String, UserRoleGrantRequest> merged = new LinkedHashMap<>();
            for (UserRoleGrantVO grant : userMapper.listRoleGrantsBySub(sub)) {
                UserRoleGrantRequest g = new UserRoleGrantRequest();
                g.setRoleCode(grant.getRoleCode());
                g.setExpireTime(grant.getExpireTime());
                merged.put(g.getRoleCode(), g);
            }
            for (String code : newRoles) {
                if (!merged.containsKey(code)) {
                    UserRoleGrantRequest g = new UserRoleGrantRequest();
                    g.setRoleCode(code);
                    g.setExpireTime(req.getExpireTime());
                    merged.put(code, g);
                }
            }
            UserUpdateRequest update = new UserUpdateRequest();
            update.setRoleGrants(new ArrayList<>(merged.values()));
            update(sub, update);
            done++;
        }
        log.info("[User] 批量授权 {} 人，角色={}，operator={}", done, newRoles, principal.operatorName());
        return done;
    }

    /** 删除用户：仅管控端 + user:delete，级联清理令牌/会话/授权码/角色关联。 */    @Transactional(rollbackFor = Exception.class)
    public void delete(String sub) {
        OidcPrincipal principal = accessGuard.requireConsole(Permission.USER_DELETE);
        if (Objects.equals(principal.sub(), sub)) {
            throw new BizException(ErrorCode.USER_SELF_DELETE, "不能删除当前登录账号");
        }
        requireUser(sub);
        ensureNotLastAdmin(sub, false, false);
        // 顺序：先让所有在途凭据失效，再删关联与主体。
        userMapper.deleteRefreshTokens(sub);
        userMapper.deleteLoginSessions(sub);
        userMapper.deleteAuthCodes(sub);
        userMapper.deleteUserRoles(sub);
        userMapper.deleteUser(sub);
        log.info("[User] 删除用户 sub={}, operator={}", sub, principal.operatorName());
    }

    private UserVO requireUser(String sub) {
        UserVO vo = userMapper.selectBySub(sub);
        if (vo == null) {
            throw new BizException(ErrorCode.USER_NOT_FOUND, "用户不存在：" + sub);
        }
        return vo;
    }

    /**
     * 保护最后一个「启用状态的管理员」：删除、停用、移除 ADMIN 角色都会触发。
     * 注意这里判断的是角色而非权限，因为「管理员角色」是数据完整性的兜底概念，
     * 与接口鉴权无关；权限点可被自由配置，不适合作为系统最后管理员的判据。
     */
    private void ensureNotLastAdmin(String sub, boolean willBeAdmin, boolean willBeEnabled) {
        UserVO target = requireUser(sub);
        boolean currentlyEnabledAdmin = userMapper.listRolesBySub(sub).contains(Permission.ROLE_ADMIN)
                && Boolean.TRUE.equals(target.getEnabled());
        if (currentlyEnabledAdmin && !(willBeAdmin && willBeEnabled)
                && userMapper.countEnabledAdmins() <= 1) {
            throw new BizException(ErrorCode.USER_LAST_ADMIN,
                    "系统必须保留至少一个启用状态的管理员");
        }
    }

    private UserVO enrich(UserVO vo) {
        if (vo == null) {
            return null;
        }
        vo.setRoles(userMapper.listRolesBySub(vo.getSub()));
        List<UserRoleGrantVO> grants = userMapper.listRoleGrantsBySub(vo.getSub());
        LocalDateTime now = LocalDateTime.now();
        grants.forEach(g -> g.setExpired(isExpired(g.getExpireTime(), now)));
        vo.setRoleGrants(grants);
        vo.setPermissions(userMapper.listPermissionsBySub(vo.getSub()));
        return vo;
    }

    /** 列表页批量填充到期明细，并用未过期角色覆盖 CSV 全量角色。 */
    private void fillGrantsForPage(List<UserVO> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        List<String> subs = rows.stream().map(UserVO::getSub)
                .filter(Objects::nonNull).distinct().toList();
        if (subs.isEmpty()) {
            return;
        }
        Map<String, List<UserRoleGrantVO>> bySub = userMapper.listRoleGrantsBySubs(subs).stream()
                .collect(Collectors.groupingBy(UserRoleGrantVO::getSub));
        LocalDateTime now = LocalDateTime.now();
        for (UserVO vo : rows) {
            List<UserRoleGrantVO> grants = bySub.getOrDefault(vo.getSub(), List.of());
            grants.forEach(g -> g.setExpired(isExpired(g.getExpireTime(), now)));
            vo.setRoleGrants(grants);
            vo.setRoles(grants.stream()
                    .filter(g -> !Boolean.TRUE.equals(g.getExpired()))
                    .map(UserRoleGrantVO::getRoleCode)
                    .distinct()
                    .toList());
        }
    }

    /** 归一化前端提交的角色授权：去空白、同角色去重（后者覆盖到期时间）、校验角色存在。 */
    private List<UserRoleGrantRequest> normalizeGrants(List<UserRoleGrantRequest> input) {
        if (input == null || input.isEmpty()) {
            return new ArrayList<>();
        }
        Map<String, UserRoleGrantRequest> byCode = new LinkedHashMap<>();
        for (UserRoleGrantRequest raw : input) {
            if (raw == null || raw.getRoleCode() == null) {
                continue;
            }
            String code = raw.getRoleCode().trim();
            if (code.isEmpty()) {
                continue;
            }
            UserRoleGrantRequest normalized = new UserRoleGrantRequest();
            normalized.setRoleCode(code);
            normalized.setExpireTime(raw.getExpireTime());
            byCode.put(code, normalized);
        }
        for (String code : byCode.keySet()) {
            if (userMapper.countRole(code) == 0) {
                throw new ParamValidateException("未知角色编码：" + code);
            }
        }
        return new ArrayList<>(byCode.values());
    }

    private static boolean isExpired(LocalDateTime expireTime, LocalDateTime now) {
        return expireTime != null && expireTime.isBefore(now);
    }

    /** 提交后的角色是否仍有效：null=永久；到期时刻按 >= 当前判定（与 SQL > NOW() 秒级口径一致）。 */
    private static boolean isActive(LocalDateTime expireTime) {
        return expireTime == null || !expireTime.isBefore(LocalDateTime.now());
    }

    private void fillRolesFromCsv(UserVO vo) {
        String csv = vo.getRoleCodes();
        vo.setRoles(csv == null || csv.isBlank() ? List.of() : Arrays.asList(csv.split(",")));
    }

    private static String hashPassword(String plain) {
        try {
            return PasswordHash.hash(plain);
        } catch (GeneralSecurityException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "口令哈希计算失败", e);
        }
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
