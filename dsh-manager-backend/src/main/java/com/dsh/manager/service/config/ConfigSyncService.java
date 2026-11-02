package com.dsh.manager.service.config;

import com.dsh.manager.domain.dto.ConfigSyncRequest;
import com.dsh.manager.domain.entity.ConfigSyncEntity;
import com.dsh.manager.domain.vo.ConfigSyncVO;
import com.dsh.manager.repository.ConfigSyncMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 配置云同步业务。零信任：服务端只存密文，不持有密钥、不解密、不对算法做语义校验。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConfigSyncService {

    private final ConfigSyncMapper configSyncMapper;

    /**
     * 上传加密配置：按 {@code (client_id, device_id)} 唯一键 upsert，覆盖旧密文。
     */
    public void sync(ConfigSyncRequest req) {
        ConfigSyncEntity entity = new ConfigSyncEntity();
        entity.setClientId(req.getClientId());
        entity.setDeviceId(req.getDeviceId());
        entity.setAlgorithm(req.getAlgorithm());
        entity.setNonce(req.getNonce());
        entity.setCipherText(req.getCipherText());
        entity.setVersion(req.getVersion());
        configSyncMapper.upsert(entity);
        log.info("[ConfigSync] 配置已同步 clientId={} deviceId={}", req.getClientId(), req.getDeviceId());
    }

    /**
     * 取该设备最近一次密文。仅当请求携带的 {@code deviceId} 与已存记录一致才会命中，
     * 否则返回 {@code null}——这是「仅同设备可恢复」的服务端兜底，防止越权拉取他人配置。
     */
    public ConfigSyncVO getLatest(String clientId, String deviceId) {
        ConfigSyncEntity e = configSyncMapper.selectLatest(clientId, deviceId);
        if (e == null) {
            return null;
        }
        ConfigSyncVO vo = new ConfigSyncVO();
        vo.setAlgorithm(e.getAlgorithm());
        vo.setNonce(e.getNonce());
        vo.setCipherText(e.getCipherText());
        vo.setVersion(e.getVersion());
        vo.setUpdatedAt(e.getUpdateTime() != null ? e.getUpdateTime() : LocalDateTime.now());
        return vo;
    }
}
