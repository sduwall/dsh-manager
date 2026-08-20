package com.dsh.manager.domain.enums;

/**
 * 双写模式。
 *
 * <p>SYNC：主表 upsert 与明细 insert 在同一事务，明细失败回滚主表，强一致；
 * ASYNC：主表实时落库，明细经本地队列异步批量写入，主表实时性优先、明细最终一致。
 */
public enum DualWriteMode {
    /** 同事务双写 */
    SYNC,
    /** 异步双写 */
    ASYNC
}
