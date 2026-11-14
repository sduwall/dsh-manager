package com.dsh.manager.service.auth;

import com.dsh.manager.domain.dto.ReportRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 上报身份覆盖契约：统计表里的 userId / userName 必须来自 OIDC token，
 * 不能信任客户端请求体（否则按用户维度统计可被伪造或整体为空）。
 */
class IdentityOverrideTest {

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    private void loginAs(String sub, String displayName) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        AuthContext.set(request, new OidcPrincipal(sub, "preferred-name", displayName,
                "user@example.com", "wall-harness-desk", "openid profile email",
                System.currentTimeMillis() / 1000L + 3600L));
    }

    @Test
    void 有token时一律覆盖请求体身份() {
        loginAs("sso-sub-001", "张三");
        ReportRequest req = new ReportRequest();
        req.setUserId("forged-id");
        req.setUserName("伪造用户");

        IdentityOverride.apply(req, ReportRequest::setUserId, ReportRequest::setUserName);

        assertThat(req.getUserId()).isEqualTo("sso-sub-001");
        assertThat(req.getUserName()).isEqualTo("张三");
    }

    @Test
    void 展示名为空时回退用户名再回退sub() {
        loginAs("sso-sub-002", "");
        ReportRequest req = new ReportRequest();
        IdentityOverride.apply(req, ReportRequest::setUserId, ReportRequest::setUserName);
        assertThat(req.getUserId()).isEqualTo("sso-sub-002");
        assertThat(req.getUserName()).isEqualTo("preferred-name");
    }

    @Test
    void 无token上下文时保留入参原值() {
        ReportRequest req = new ReportRequest();
        req.setUserId("legacy-id");
        req.setUserName("离线任务");

        IdentityOverride.apply(req, ReportRequest::setUserId, ReportRequest::setUserName);

        assertThat(req.getUserId()).isEqualTo("legacy-id");
        assertThat(req.getUserName()).isEqualTo("离线任务");
    }

    @Test
    void 超长身份按统计表列宽截断() {
        loginAs("s".repeat(100), "n".repeat(200));
        ReportRequest req = new ReportRequest();

        IdentityOverride.apply(req, ReportRequest::setUserId, ReportRequest::setUserName);

        assertThat(req.getUserId()).hasSize(64);
        assertThat(req.getUserName()).hasSize(128);
    }
}
