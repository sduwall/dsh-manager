package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.ConfigSyncEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 配置同步 Mapper。
 *
 * <p>按 {@code (client_id, device_id)} 唯一键 upsert，确保每个设备仅保留最近一份密文。
 */
@Mapper
public interface ConfigSyncMapper extends BaseMapper<ConfigSyncEntity> {

    @Insert("INSERT INTO tbl_config_sync (client_id, device_id, algorithm, nonce, cipher_text, version, create_time, update_time) "
            + "VALUES (#{clientId}, #{deviceId}, #{algorithm}, #{nonce}, #{cipherText}, #{version}, NOW(), NOW()) "
            + "ON DUPLICATE KEY UPDATE algorithm=#{algorithm}, nonce=#{nonce}, cipher_text=#{cipherText}, version=#{version}, update_time=NOW()")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int upsert(ConfigSyncEntity entity);

    @Select("SELECT * FROM tbl_config_sync WHERE client_id = #{clientId} AND device_id = #{deviceId} "
            + "ORDER BY update_time DESC LIMIT 1")
    ConfigSyncEntity selectLatest(@Param("clientId") String clientId, @Param("deviceId") String deviceId);
}
