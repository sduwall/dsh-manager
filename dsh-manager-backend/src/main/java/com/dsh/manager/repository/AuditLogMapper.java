package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.AuditLog;
import org.apache.ibatis.annotations.Mapper;

/** 审计日志（只追加）。 */
@Mapper
public interface AuditLogMapper extends BaseMapper<AuditLog> {
}
