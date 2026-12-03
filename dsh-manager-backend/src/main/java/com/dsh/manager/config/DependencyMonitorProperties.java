package com.dsh.manager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 依赖节点清单：告诉「运行状态」页除本实例连的那个入口外，还有哪些 MySQL / Redis 节点要一起看。
 *
 * <p>背景：单实例自检只能证明「本实例配置的那个地址通」，MySQL 主从、Redis Cluster
 * 里其他节点挂了这里依然全绿。配置了清单后逐节点探测，故障定位不再靠猜。
 *
 * <p>写法：{@code host:port}，可加 {@code #备注}，例如
 * <pre>
 * dsh:
 *   monitor:
 *     dependencies:
 *       db-nodes:
 *         - 10.0.0.11:3306#主库
 *         - 10.0.0.12:3306#只读副本
 *       redis-nodes:
 *         - 10.0.0.21:6379#node-1
 * </pre>
 * 不配置时退化为原来的单入口检查，并在明细里注明「仅本实例入口」。
 */
@Data
@Component
@ConfigurationProperties(prefix = "dsh.monitor.dependencies")
public class DependencyMonitorProperties {

    /** MySQL 节点清单；不填则不额外探测。 */
    private List<String> dbNodes = new ArrayList<>();

    /** Redis 节点清单；不填则不额外探测。 */
    private List<String> redisNodes = new ArrayList<>();

    /** 单节点探测超时（毫秒）。 */
    private int timeoutMs = 2000;
}
