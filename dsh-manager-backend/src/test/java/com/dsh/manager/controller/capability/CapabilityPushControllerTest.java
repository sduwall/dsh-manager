package com.dsh.manager.controller.capability;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.vo.CapabilityPushTokenVO;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.push.CentrifugoService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CapabilityPushControllerTest {

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void tokenUsesCurrentOidcSubject() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        AuthContext.set(request, new OidcPrincipal("u-42", "alice", "Alice", null,
                "dsh-manager-console", "openid", 0L));

        CentrifugoService service = mock(CentrifugoService.class);
        CapabilityPushTokenVO vo = CapabilityPushTokenVO.builder()
                .enabled(true).url("ws://x").token("jwt").channel("c").expiresAt(123L).build();
        when(service.issueToken("u-42", "Alice", "wall-harness-desk", "0.0.6",
                "192.168.1.10", "8C:17:59:4C:D7:1D", "web", "team-a", "client-abc")).thenReturn(vo);

        ApiResult<CapabilityPushTokenVO> result = new CapabilityPushController(service)
                .token("wall-harness-desk", "0.0.6", "192.168.1.10", "8C:17:59:4C:D7:1D", "web", "team-a", "client-abc");

        assertEquals(0, result.getCode());
        assertSame(vo, result.getData());
        // 展示名取 displayName（Alice），客户端信息与网络/运行上下文原样透传；clientId 供通知频道授权。
        verify(service).issueToken("u-42", "Alice", "wall-harness-desk", "0.0.6",
                "192.168.1.10", "8C:17:59:4C:D7:1D", "web", "team-a", "client-abc");
    }
}
