package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.InstanceStatus;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 实例心跳表。写入必须是「按 instance_id 覆盖」的幂等 upsert：
 * 多实例并发各写自己那行，重启后同一实例仍是同一行，不会堆出历史垃圾。
 */
@Mapper
public interface InstanceStatusMapper extends BaseMapper<InstanceStatus> {

    @Insert("""
            INSERT INTO `tbl_instance_status`
                (`instance_id`, `service_name`, `hostname`, `ip`, `port`, `version`,
                 `start_time`, `heartbeat_time`, `snapshot_json`, `create_time`)
            VALUES
                (#{instanceId}, #{serviceName}, #{hostname}, #{ip}, #{port}, #{version},
                 #{startTime}, #{heartbeatTime}, #{snapshotJson}, #{createTime})
            ON DUPLICATE KEY UPDATE
                `service_name` = VALUES(`service_name`),
                `hostname` = VALUES(`hostname`),
                `ip` = VALUES(`ip`),
                `port` = VALUES(`port`),
                `version` = VALUES(`version`),
                `start_time` = VALUES(`start_time`),
                `heartbeat_time` = VALUES(`heartbeat_time`),
                `snapshot_json` = VALUES(`snapshot_json`)
            """)
    int upsert(InstanceStatus row);

    /** 心跳早于阈值视为长时间离线，直接清理，避免下线的机器长期占着列表。 */
    @Delete("DELETE FROM `tbl_instance_status` WHERE `heartbeat_time` < #{before}")
    int deleteStale(@Param("before") LocalDateTime before);

    @Select("SELECT `heartbeat_time` FROM `tbl_instance_status` WHERE `instance_id` = #{instanceId}")
    LocalDateTime selectHeartbeat(@Param("instanceId") String instanceId);

    /** 心跳倒序：最近活跃的实例排在前面（字段名靠 map-underscore-to-camel-case 映射）。 */
    @Select("SELECT * FROM `tbl_instance_status` ORDER BY `heartbeat_time` DESC")
    List<InstanceStatus> selectAllOrderByHeartbeat();
}
