package com.dsh.manager.service.audit;

import com.dsh.manager.common.annotation.ReadOnlyApi;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.method.HandlerMethod;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** 只读 POST 与写 POST 的区分：注解标记 + 过滤器跳过。 */
class AuditReadOnlyTest {

    /** 测试用控制器：一个查询、一个变更。 */
    static class StubController {
        @ReadOnlyApi
        public Object query() {
            return null;
        }

        public Object change() {
            return null;
        }
    }

    @Test
    void interceptorMarksAnnotatedHandlerAsReadOnly() throws Exception {
        AuditInterceptor interceptor = new AuditInterceptor();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/feedback/list");
        HandlerMethod handler = new HandlerMethod(new StubController(),
                StubController.class.getMethod("query"));

        interceptor.afterCompletion(request, new MockHttpServletResponse(), handler, null);

        assert request.getAttribute(AuditInterceptor.SKIP_ATTRIBUTE) == Boolean.TRUE;
    }

    @Test
    void interceptorLeavesMutationHandlerUntouched() throws Exception {
        AuditInterceptor interceptor = new AuditInterceptor();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/feedback/status");
        HandlerMethod handler = new HandlerMethod(new StubController(),
                StubController.class.getMethod("change"));

        interceptor.afterCompletion(request, new MockHttpServletResponse(), handler, null);

        assert request.getAttribute(AuditInterceptor.SKIP_ATTRIBUTE) == null;
    }

    @Test
    void filterSkipsReadOnlyRequest() throws Exception {
        AuditService service = mock(AuditService.class);
        AuditFilter filter = filter(service);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/feedback/list");
        request.setAttribute(AuditInterceptor.SKIP_ATTRIBUTE, Boolean.TRUE);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        verify(service, never()).record(any());
    }

    @Test
    void filterRecordsMutationRequest() throws Exception {
        AuditService service = mock(AuditService.class);
        AuditFilter filter = filter(service);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/feedback/status");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        verify(service).record(any());
    }

    private AuditFilter filter(AuditService service) {
        AuditFilter filter = new AuditFilter(service);
        ReflectionTestUtils.setField(filter, "ignorePaths", "");
        return filter;
    }
}
