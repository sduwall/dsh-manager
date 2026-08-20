package com.dsh.manager.service.query;

import com.dsh.manager.domain.dto.ExceptionQueryCondition;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.repository.ClientSessionReportMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;

/**
 * 异常会话查询测试：分页与 exceptionInfo 摘要截断。
 */
@ExtendWith(MockitoExtension.class)
class ExceptionQueryServiceTest {

    @Mock
    private ClientSessionReportMapper mapper;

    private ExceptionQueryService service;

    @BeforeEach
    void setUp() {
        service = new ExceptionQueryService(mapper);
    }

    @Test
    void listExceptions_截断超长异常摘要() {
        ClientSessionReport s = new ClientSessionReport();
        s.setClientId("client-002");
        s.setStatus("TIMEOUT");
        s.setExceptionInfo("x".repeat(500));
        when(mapper.selectExceptionPage(any(), anyInt(), anyInt())).thenReturn(List.of(s));
        when(mapper.countExceptions(any())).thenReturn(1L);

        PageResult<ClientSessionReport> result = service.listExceptions(new ExceptionQueryCondition());

        assertThat(result.getTotal()).isEqualTo(1L);
        assertThat(result.getList().get(0).getExceptionInfo()).hasSize(200);
    }

    @Test
    void listExceptions_短异常不截断() {
        ClientSessionReport s = new ClientSessionReport();
        s.setClientId("client-003");
        s.setExceptionInfo("内存不足");
        when(mapper.selectExceptionPage(any(), anyInt(), anyInt())).thenReturn(List.of(s));
        when(mapper.countExceptions(any())).thenReturn(1L);

        PageResult<ClientSessionReport> result = service.listExceptions(new ExceptionQueryCondition());
        assertThat(result.getList().get(0).getExceptionInfo()).isEqualTo("内存不足");
    }
}
