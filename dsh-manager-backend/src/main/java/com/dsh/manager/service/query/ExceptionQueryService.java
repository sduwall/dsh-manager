package com.dsh.manager.service.query;

import com.dsh.manager.domain.dto.ExceptionQueryCondition;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.repository.ClientSessionReportMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.beans.BeanUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 异常会话查询：status=TIMEOUT 或 exception_info 非空；返回 exceptionInfo 摘要（前 200 字符）。
 * SUPERSEDED（重启后被新会话接续）属正常收口，不计入异常。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExceptionQueryService {

    private static final int EXCEPTION_SUMMARY_LEN = 200;

    private final ClientSessionReportMapper sessionMapper;

    /**
     * 异常会话分页列表；exceptionInfo 截断为摘要，完整内容查看会话详情/时序。
     */
    public PageResult<ClientSessionReport> listExceptions(ExceptionQueryCondition cond) {
        cond.validate();
        int offset = (cond.page() - 1) * cond.size();
        List<ClientSessionReport> list = sessionMapper.selectExceptionPage(cond, offset, cond.size());
        long total = sessionMapper.countExceptions(cond);
        return new PageResult<>(summarize(list), total, cond.page(), cond.size());
    }

    /** 复制实体并截断 exceptionInfo 为摘要（避免污染缓存/复用对象）。 */
    private List<ClientSessionReport> summarize(List<ClientSessionReport> source) {
        List<ClientSessionReport> result = new ArrayList<>(source.size());
        for (ClientSessionReport s : source) {
            ClientSessionReport copy = new ClientSessionReport();
            BeanUtils.copyProperties(s, copy);
            if (copy.getExceptionInfo() != null && copy.getExceptionInfo().length() > EXCEPTION_SUMMARY_LEN) {
                copy.setExceptionInfo(copy.getExceptionInfo().substring(0, EXCEPTION_SUMMARY_LEN));
            }
            result.add(copy);
        }
        return result;
    }
}
