package com.dsh.manager.service.system;

import com.dsh.manager.domain.dto.MonitorNodeRequest;
import com.dsh.manager.domain.entity.MonitorNode;
import com.dsh.manager.domain.vo.MonitorNodeVO;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.MonitorNodeMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 依赖节点清单的维护与读取。
 *
 * <p>清单存在 {@code tbl_monitor_node}，管控端改完即时生效：本实例写库后立刻清缓存，
 * 其他实例最多等 10s（{@link #CACHE_TTL_MS}）自然过期，不需要重启任何服务。
 *
 * <p>为什么缓存：状态页每 30s 刷新、每个实例每 15s 心跳都会取一次清单，
 * 每次都查表没必要；10s 的滞后对「加一台节点」这种操作完全够用。
 */
@Slf4j
@Service
public class MonitorNodeService {

    private static final long CACHE_TTL_MS = 10_000;

    private final MonitorNodeMapper mapper;

    private volatile List<MonitorNode> cachedEnabled = List.of();
    private volatile long cachedAt = 0L;

    public MonitorNodeService(MonitorNodeMapper mapper) {
        this.mapper = mapper;
    }

    /** 体检用：只取启用的节点，带 10s 缓存。 */
    public List<MonitorNode> listEnabled() {
        long now = System.currentTimeMillis();
        if (now - cachedAt <= CACHE_TTL_MS) {
            return cachedEnabled;
        }
        synchronized (this) {
            if (now - cachedAt > CACHE_TTL_MS) {
                try {
                    cachedEnabled = List.copyOf(mapper.selectEnabledOrdered());
                } catch (Exception e) {
                    // 读库失败沿用上一份清单，别让状态页因为「读配置」而整页异常
                    log.warn("[MonitorNode] 读取节点清单失败，沿用上一次结果：{}", e.getMessage());
                }
                cachedAt = now;
            }
            return cachedEnabled;
        }
    }

    /** 管理端：全部节点（含停用），不走缓存，保证列表所见即所得。 */
    public List<MonitorNodeVO> listAll() {
        List<MonitorNodeVO> out = new ArrayList<>();
        for (MonitorNode node : mapper.selectAllOrdered()) {
            out.add(toVO(node));
        }
        return out;
    }

    @Transactional
    public MonitorNodeVO create(MonitorNodeRequest req) {
        MonitorNode node = new MonitorNode();
        apply(node, req, true);
        node.setCreateTime(LocalDateTime.now());
        node.setUpdateTime(LocalDateTime.now());
        try {
            mapper.insert(node);
        } catch (DuplicateKeyException e) {
            throw new ParamValidateException("同一类型下该 host:port 已存在");
        }
        invalidate();
        return toVO(node);
    }

    @Transactional
    public MonitorNodeVO update(Long id, MonitorNodeRequest req) {
        MonitorNode node = mapper.selectById(id);
        if (node == null) {
            throw new ParamValidateException("节点不存在：" + id);
        }
        apply(node, req, false);
        node.setUpdateTime(LocalDateTime.now());
        try {
            mapper.updateById(node);
        } catch (DuplicateKeyException e) {
            throw new ParamValidateException("同一类型下该 host:port 已存在");
        }
        invalidate();
        return toVO(node);
    }

    @Transactional
    public void delete(Long id) {
        mapper.deleteById(id);
        invalidate();
    }

    /** 写操作后清缓存：本实例立即生效，其他实例 10s 内自然过期。 */
    public void invalidate() {
        cachedAt = 0L;
    }

    private void apply(MonitorNode node, MonitorNodeRequest req, boolean isCreate) {
        if (req == null) {
            throw new ParamValidateException("请求不能为空");
        }
        String type = StringUtils.hasText(req.getNodeType())
                ? req.getNodeType().trim().toUpperCase(Locale.ROOT)
                : (isCreate ? "MYSQL" : node.getNodeType());
        if (!List.of("MYSQL", "REDIS").contains(type)) {
            throw new ParamValidateException("节点类型只能是 MYSQL 或 REDIS");
        }
        String host = req.getHost() == null ? (isCreate ? "" : node.getHost()) : req.getHost().trim();
        if (!StringUtils.hasText(host)) {
            throw new ParamValidateException("主机不能为空");
        }
        if (host.length() > 160) {
            throw new ParamValidateException("主机名过长（最多 160 字符）");
        }
        if (host.contains(" ") || host.contains("/") || host.contains(":")) {
            // 端口单独一列，避免「host:port 又带一次端口」这种手误
            throw new ParamValidateException("主机只填 host 或 IP，端口请单独填写");
        }
        Integer port = req.getPort() == null ? (isCreate ? null : node.getPort()) : req.getPort();
        if (port == null || port <= 0 || port > 65535) {
            throw new ParamValidateException("端口必须在 1-65535 之间");
        }
        String label = req.getLabel() == null ? (isCreate ? "" : node.getLabel()) : req.getLabel().trim();
        if (label.length() > 64) {
            throw new ParamValidateException("备注最多 64 字符");
        }
        node.setNodeType(type);
        node.setHost(host);
        node.setPort(port);
        node.setLabel(label);
        node.setEnabled(req.getEnabled() == null ? (isCreate ? 1 : node.getEnabled()) : (req.getEnabled() > 0 ? 1 : 0));
        node.setSortOrder(req.getSortOrder() == null ? (isCreate ? 0 : node.getSortOrder()) : req.getSortOrder());
    }

    private MonitorNodeVO toVO(MonitorNode node) {
        MonitorNodeVO vo = new MonitorNodeVO();
        vo.setId(node.getId());
        vo.setNodeType(node.getNodeType());
        vo.setHost(node.getHost());
        vo.setPort(node.getPort());
        vo.setLabel(node.getLabel());
        vo.setEnabled(node.getEnabled());
        vo.setSortOrder(node.getSortOrder());
        vo.setCreateTime(node.getCreateTime());
        vo.setUpdateTime(node.getUpdateTime());
        return vo;
    }
}
