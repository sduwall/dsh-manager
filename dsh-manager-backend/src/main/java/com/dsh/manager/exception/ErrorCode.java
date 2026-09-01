package com.dsh.manager.exception;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 统一错误码（与需求 6.2 一致）。
 *
 * <table>
 *   <caption>错误码定义</caption>
 *   <tr><th>code</th><th>message</th><th>说明</th></tr>
 *   <tr><td>0</td><td>success</td><td>成功</td></tr>
 *   <tr><td>40001</td><td>参数校验失败</td><td>必填字段缺失或格式非法</td></tr>
 *   <tr><td>40101</td><td>鉴权失败</td><td>API Key/Token 缺失或无效</td></tr>
 *   <tr><td>40401</td><td>会话不存在</td><td>HEARTBEAT/CLOSE 找不到对应会话且未补建</td></tr>
 *   <tr><td>40402</td><td>模型不存在</td><td>模型编辑/删除时目标记录不存在或已删除</td></tr>
 *   <tr><td>40403</td><td>版本不存在</td><td>版本编辑/发布/下线/删除时目标记录不存在或已删除</td></tr>
 *   <tr><td>40404</td><td>反馈不存在</td><td>反馈记录不存在</td></tr>
 *   <tr><td>40901</td><td>版本号已存在</td><td>重复发布同一版本号（集群并发发布由 DB 唯一索引仲裁）</td></tr>
 *   <tr><td>42901</td><td>提交过于频繁</td><td>意见反馈提交触发限流</td></tr>
 *   <tr><td>50001</td><td>服务内部错误</td><td>数据库写入失败等</td></tr>
 * </table>
 */
@Getter
@AllArgsConstructor
public enum ErrorCode {

    SUCCESS(0, "success"),
    PARAM_INVALID(40001, "参数校验失败"),
    AUTH_FAILED(40101, "鉴权失败"),
    SESSION_NOT_FOUND(40401, "会话不存在"),
    MODEL_NOT_FOUND(40402, "模型不存在"),
    RELEASE_NOT_FOUND(40403, "版本不存在"),
    FEEDBACK_NOT_FOUND(40404, "反馈不存在"),
    VERSION_ALREADY_EXISTS(40901, "版本号已存在"),
    TOO_MANY_REQUESTS(42901, "提交过于频繁"),
    INTERNAL_ERROR(50001, "服务内部错误"),

    TOKEN_EXPIRE(40102, "token 过期");

    private final int code;
    private final String message;
}
