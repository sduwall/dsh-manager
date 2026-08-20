package com.dsh.manager.service.cache;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 在线会话 ZSet 服务。
 *
 * <p>Redis 启用：{@code online:sessions} ZSet，member={@code {clientId}#{loginTime}}，
 * score=last_heartbeat_time 毫秒。在线人数 {@code ZCARD} O(1)，超时扫描 {@code ZRANGEBYSCORE} O(logN+m)。
 * Redis 关闭/故障：NoOp 空实现，超时扫描回退扫主表 {@code status=ONLINE}。
 */
public interface OnlineZSetService {

    /** 添加/更新在线成员（LOGIN/HEARTBEAT 后调用，score=lastHeartbeat 毫秒）。 */
    void addOnline(String clientId, LocalDateTime loginTime, LocalDateTime lastHeartbeat);

    /** 移除在线成员（CLOSE/TIMEOUT 后调用）。 */
    void removeOnline(String clientId, LocalDateTime loginTime);

    /** 超时扫描：返回 score < maxScore 的成员（maxScore = now - threshold 毫秒）。 */
    Set<String> rangeByScore(long maxScore);

    /** 在线总数（{@code ZCARD}）。Redis 关闭返回 -1，调用方回退 DB count。 */
    long countOnline();
}
