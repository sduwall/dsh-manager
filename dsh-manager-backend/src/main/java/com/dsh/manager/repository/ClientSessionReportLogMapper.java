package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.ClientSessionReportLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 上报明细日志 Mapper。
 *
 * <p>插入时不写 create_time / server_time 列，由 DB 默认值填充；
 * server_time 为 {@code DATETIME(3)} 毫秒精度。
 */
@Mapper
public interface ClientSessionReportLogMapper extends BaseMapper<ClientSessionReportLog> {

    /** 追加一条上报明细流水。 */
    int insertLog(ClientSessionReportLog entity);

    /** ASYNC 模式批量追加明细流水（单条多 VALUES，批大小由配置控制）。 */
    int batchInsert(@Param("list") List<ClientSessionReportLog> list);

    /** 按 clientId + loginTime 查上报时序（命中 idx_client_login），按 server_time 升序。 */
    List<ClientSessionReportLog> selectTimeline(@Param("clientId") String clientId,
                                                  @Param("loginTime") LocalDateTime loginTime,
                                                  @Param("limit") int limit);
}
