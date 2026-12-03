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
    FEEDBACK_ATTACHMENT_NOT_FOUND(40408, "反馈附件不存在"),
    VERSION_ALREADY_EXISTS(40901, "版本号已存在"),
    TOO_MANY_REQUESTS(42901, "提交过于频繁"),
    INTERNAL_ERROR(50001, "服务内部错误"),

    // ===== 用户管理 / RBAC =====
    FORBIDDEN(40301, "无权限执行该操作"),
    USER_NOT_FOUND(40405, "用户不存在"),
    USERNAME_EXISTS(40902, "用户名已存在"),
    USER_LAST_ADMIN(40903, "不能删除或降级最后一个管理员"),
    USER_SELF_DELETE(40904, "不能删除当前登录账号"),
    ROLE_NOT_FOUND(40406, "角色不存在"),
    PERMISSION_NOT_FOUND(40407, "权限点不存在"),
    ROLE_ALREADY_EXISTS(40905, "角色编码已存在"),
    ROLE_BUILTIN_PROTECTED(40906, "内置角色不允许删除"),
    ROLE_IN_USE(40907, "角色仍有用户关联，请先转移用户"),
    MENU_NOT_FOUND(40409, "菜单不存在"),

    // ===== 插件 / 技能目录 =====
    CATALOG_NOT_FOUND(40410, "插件或技能不存在"),
    CATALOG_IN_USE(40908, "插件或技能仍被工作台引用"),

    // ===== 版本修正工单 =====
    COMPAT_FIX_NOT_FOUND(40411, "版本修正工单不存在"),
    COMPAT_FIX_STATE_INVALID(40909, "工单状态不允许该操作"),

    TOKEN_EXPIRE(40102, "token 过期");

    private final int code;
    private final String message;
}
