package com.dsh.manager.service.user;

import com.dsh.manager.domain.dto.BatchUserRolesRequest;
import com.dsh.manager.domain.dto.UserRoleGrantRequest;
import com.dsh.manager.domain.dto.UserUpdateRequest;
import com.dsh.manager.domain.vo.UserRoleGrantVO;
import com.dsh.manager.domain.vo.UserVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.repository.UserMapper;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.notice.NoticeService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 用户-角色授权到期能力的服务层单测：
 * 到期时间透传、enrich 过期标记、最后管理员保护、批量授权保留已有到期。
 */
@ExtendWith(MockitoExtension.class)
class UserServiceExpireTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private AccessGuard accessGuard;
    @Mock
    private NoticeService noticeService;
    @Mock
    private MenuService menuService;

    @InjectMocks
    private UserService userService;

    private OidcPrincipal admin;

    @BeforeEach
    void setUp() {
        admin = new OidcPrincipal("u-admin", "admin", "管理员", null,
                "dsh-manager-console", "openid", 0L,
                List.of("ADMIN"), List.of(Permission.USER_UPDATE_ANY));
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        AuthContext.set(request, admin);
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    private UserVO enabledUser(String sub) {
        UserVO vo = new UserVO();
        vo.setSub(sub);
        vo.setEnabled(true);
        vo.setDisplayName("测试用户");
        vo.setEmail("u@example.com");
        return vo;
    }

    private UserRoleGrantVO grant(String code, LocalDateTime expire) {
        UserRoleGrantVO g = new UserRoleGrantVO();
        g.setRoleCode(code);
        g.setExpireTime(expire);
        return g;
    }

    @Test
    void update_persistsExpireTimeAndMarksExpiredInEnrich() {
        String sub = "u1";
        LocalDateTime future = LocalDateTime.now().plusDays(7);
        when(accessGuard.isConsoleClient(admin)).thenReturn(true);
        when(userMapper.selectBySub(sub)).thenReturn(enabledUser(sub));
        when(userMapper.countRole("USER")).thenReturn(1L);
        when(userMapper.listRolesBySub(sub)).thenReturn(List.of("USER"));
        when(userMapper.selectPasswordHash(sub)).thenReturn("hash");
        when(userMapper.listRoleGrantsBySub(sub)).thenReturn(List.of(
                grant("USER", future),
                grant("TEMP", LocalDateTime.now().minusDays(1))));
        when(userMapper.listPermissionsBySub(sub)).thenReturn(List.of());

        UserUpdateRequest req = new UserUpdateRequest();
        req.setEnabled(true);
        UserRoleGrantRequest userGrant = new UserRoleGrantRequest();
        userGrant.setRoleCode("USER");
        userGrant.setExpireTime(future);
        req.setRoleGrants(List.of(userGrant));

        UserVO result = userService.update(sub, req);

        verify(userMapper).deleteUserRoles(sub);
        verify(userMapper).insertUserRole(sub, "USER", future);
        verify(menuService).invalidate(sub);

        assertNotNull(result.getRoleGrants());
        assertTrue(result.getRoleGrants().stream()
                .filter(g -> "TEMP".equals(g.getRoleCode()))
                .findFirst().orElseThrow().getExpired(),
                "过去的到期时间应被标记为已过期");
        assertFalse(result.getRoleGrants().stream()
                .filter(g -> "USER".equals(g.getRoleCode()))
                .findFirst().orElseThrow().getExpired(),
                "未来的到期时间不应标记为过期");
    }

    @Test
    void update_lastActiveAdminCannotBeRemoved() {
        String sub = "u-admin";
        when(accessGuard.isConsoleClient(admin)).thenReturn(true);
        when(userMapper.selectBySub(sub)).thenReturn(enabledUser(sub));
        when(userMapper.countRole("USER")).thenReturn(1L);
        when(userMapper.listRolesBySub(sub)).thenReturn(List.of("ADMIN"));
        when(userMapper.countEnabledAdmins()).thenReturn(1L);

        UserUpdateRequest req = new UserUpdateRequest();
        req.setEnabled(true);
        UserRoleGrantRequest userGrant = new UserRoleGrantRequest();
        userGrant.setRoleCode("USER");
        req.setRoleGrants(List.of(userGrant));

        assertThrows(BizException.class, () -> userService.update(sub, req),
                "移除最后一个启用管理员应被拒绝");
        verify(userMapper, never()).deleteUserRoles(anyString());
        verify(userMapper, never()).insertUserRole(anyString(), anyString(), any());
    }

    @Test
    void batchGrant_keepsExistingExpireAndAppliesBatchExpireToNewRoles() {
        // 桩掉内部 update，只验证批量合并后的授权列表（保留旧到期、新角色用统一到期）。
        UserService spy = spy(userService);
        doReturn(enabledUser("u1")).when(spy).update(anyString(), any(UserUpdateRequest.class));

        LocalDateTime oldExpire = LocalDateTime.now().minusDays(10);
        LocalDateTime batchExpire = LocalDateTime.now().plusDays(30);

        when(accessGuard.requireConsole(Permission.USER_UPDATE_ANY)).thenReturn(admin);
        when(userMapper.countRole(anyString())).thenReturn(1L);
        when(userMapper.listRoleGrantsBySub("u1")).thenReturn(List.of(
                grant("USER", oldExpire),
                grant("MENU_DASH", null)));

        BatchUserRolesRequest req = new BatchUserRolesRequest();
        req.setSubs(List.of("u1"));
        req.setRoles(List.of("USER", "ADMIN"));
        req.setExpireTime(batchExpire);

        int affected = spy.batchGrantRoles(req);
        assertEquals(1, affected);

        ArgumentCaptor<UserUpdateRequest> captor = ArgumentCaptor.forClass(UserUpdateRequest.class);
        verify(spy).update(eq("u1"), captor.capture());

        Map<String, LocalDateTime> byCode = new HashMap<>();
        for (UserRoleGrantRequest g : captor.getValue().getRoleGrants()) {
            byCode.put(g.getRoleCode(), g.getExpireTime());
        }
        assertEquals(oldExpire, byCode.get("USER"), "已存在角色必须保留原到期，不被批量时间覆盖");
        assertNull(byCode.get("MENU_DASH"), "菜单角色应原样保留（永久）");
        assertEquals(batchExpire, byCode.get("ADMIN"), "新授予角色应使用批量统一到期时间");
    }
}
