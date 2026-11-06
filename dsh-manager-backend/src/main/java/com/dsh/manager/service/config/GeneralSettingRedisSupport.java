package com.dsh.manager.service.config;

/**
 * 通用配置的 Redis 可选加速层。
 *
 * <p>严格遵循「DB 唯一真实源」：Redis 里放的是<b>带版本的只读副本</b>和瞬时通知，
 * 不是配置的写入目标。读取时先校验版本，失配即回源 DB；写 Redis 失败不影响主流程。
 * 与项目既有的 NoOp / Redis 双实现范式一致：redis.enabled=false 时装配 NoOp 实现。
 */
public interface GeneralSettingRedisSupport {

    /** Redis 加速层是否可用。 */
    boolean isEnabled();

    /** 广播版本变更（消息体只有版本号，不含任何配置值）。 */
    void publishVersion(long version);

    /**
     * 冷启动读只读快照：仅当 Redis 记录的版本与 DB 当前版本一致才返回。
     *
     * @return 全量配置行 JSON（含 id / code / name / value，与本地文件快照同结构）；
     *         版本不一致 / 快照过期 / Redis 故障时返回 null
     */
    String readSnapshot(long expectedVersion);

    /** 写带版本只读快照（保存成功后调用，失败仅记 WARN）。 */
    void writeSnapshot(long version, String rowsJson);
}
