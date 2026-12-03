package com.dsh.manager.controller.notice;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.annotation.ReadOnlyApi;
import com.dsh.manager.domain.dto.NoticeCreateRequest;
import com.dsh.manager.domain.dto.NoticeQueryCondition;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.vo.NoticeVO;
import com.dsh.manager.domain.vo.NoticeReadersVO;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.notice.NoticeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 通知中心接口：管控端「我的通知」与桌面客户端增量拉取共用一个服务。
 *
 * <p>读接口不需要额外权限点——能登录就能看「发给自己的通知」，服务端已按
 * ALL / USER(sub) / CLIENT(clientId) 过滤，不存在越权读到别人的可能。
 * 发布、删除、查看已读统计属治理动作，需要 {@code notice:manage}。
 *
 * <p>「标记已读」虽然走 POST，但只是幂等状态位，不进审计（{@link ReadOnlyApi}），
 * 否则审计表会被翻通知的动作刷屏。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/notice")
@RequiredArgsConstructor
public class NoticeController {

    private final NoticeService noticeService;
    private final AccessGuard accessGuard;

    // ===== 读者视角 =====

    /** 我的通知（管控端）：分页，默认按 id 倒序。 */
    @GetMapping("/mine")
    public ApiResult<PageResult<NoticeVO>> mine(@RequestParam(defaultValue = "false") boolean onlyUnread,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        OidcPrincipal principal = AuthContext.require();
        return ApiResult.success(noticeService.pageForReader(principal.sub(), principal.sub(), null,
                onlyUnread, page, size));
    }

    /** 未读数：顶栏铃铛角标，60s 轮询一次。 */
    @GetMapping("/unread-count")
    public ApiResult<Long> unreadCount(@RequestParam(required = false) String clientId) {
        OidcPrincipal principal = AuthContext.current();
        String sub = principal == null ? null : principal.sub();
        String cid = normalizeClientId(clientId);
        String reader = cid.isEmpty() ? sub : cid;
        return ApiResult.success(noticeService.unreadCount(reader, sub, cid.isEmpty() ? null : cid));
    }

    @ReadOnlyApi
    @PostMapping("/read/{id}")
    public ApiResult<Void> markRead(@PathVariable Long id,
                                    @RequestParam(required = false) String clientId) {
        OidcPrincipal principal = AuthContext.require();
        String cid = normalizeClientId(clientId);
        String reader = cid.isEmpty() ? principal.sub() : cid;
        // 打一行标记已读的日志：客户端回写不生效时，一眼能看出「请求没到」还是「到了但没带 clientId」。
        log.info("[Notice] markRead id={} readerType={} reader={}", id, readerType(cid), reader);
        noticeService.markRead(reader, id, readerType(cid));
        return ApiResult.success();
    }

    @ReadOnlyApi
    @PostMapping("/read-all")
    public ApiResult<Integer> markAllRead(@RequestParam(required = false) String clientId) {
        OidcPrincipal principal = AuthContext.require();
        String cid = normalizeClientId(clientId);
        String reader = cid.isEmpty() ? principal.sub() : cid;
        log.info("[Notice] markAllRead readerType={} reader={}", readerType(cid), reader);
        return ApiResult.success(noticeService.markAllRead(reader, readerType(cid), principal.sub(), cid));
    }

    /**
     * clientId 归一化：空串、前端把 undefined/null 拼进 query 的情况都当「没带」，
     * 否则会被当成真实设备标识，在已读表里留下一条脏数据。
     */
    private static String normalizeClientId(String clientId) {
        if (clientId == null) {
            return "";
        }
        String v = clientId.trim();
        if (v.isEmpty() || "undefined".equalsIgnoreCase(v) || "null".equalsIgnoreCase(v)) {
            return "";
        }
        return v;
    }

    /** 已读记到哪个端：带 clientId 就是客户端（按设备去重），否则是管控端（按账号去重）。 */
    private static String readerType(String clientId) {
        return clientId == null || clientId.isBlank() ? "CONSOLE" : "CLIENT";
    }

    /**
     * 客户端增量拉取：{@code sinceId} 之后的通知，最多 50 条。
     *
     * <p>客户端既有 Bearer 身份（SSO 登录后由 Rust 注入），也可能带着 clientId；
     * 两者都给时取并集（个人通知 + 本机通知 + 全员公告）。
     */
    @GetMapping("/feed")
    public ApiResult<List<NoticeVO>> feed(@RequestParam(required = false) String clientId,
                                          @RequestParam(required = false) Long sinceId,
                                          @RequestParam(defaultValue = "20") int limit) {
        OidcPrincipal principal = AuthContext.current();
        String sub = principal == null ? null : principal.sub();
        String cid = normalizeClientId(clientId);
        String reader = cid.isEmpty() ? sub : cid;
        return ApiResult.success(noticeService.feed(reader, sub, cid.isEmpty() ? null : cid, sinceId, limit));
    }

    // ===== 管理端（notice:manage） =====

    @ReadOnlyApi
    @PostMapping("/list")
    public ApiResult<PageResult<NoticeVO>> list(@RequestBody(required = false) NoticeQueryCondition cond) {
        accessGuard.requireConsole(Permission.NOTICE_MANAGE);
        return ApiResult.success(noticeService.page(cond));
    }

    @PostMapping("/create")
    public ApiResult<NoticeVO> create(@RequestBody NoticeCreateRequest req) {
        OidcPrincipal principal = accessGuard.requireConsole(Permission.NOTICE_MANAGE);
        return ApiResult.success(noticeService.create(req, principal));
    }

    @PostMapping("/delete/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        accessGuard.requireConsole(Permission.NOTICE_MANAGE);
        noticeService.delete(id);
        return ApiResult.success();
    }

    /** 已读明细：哪些账号、哪些设备读过。列表上的「3 人 / 5 台」点进去就是这个。 */
    @ReadOnlyApi
    @GetMapping("/{id}/readers")
    public ApiResult<NoticeReadersVO> readers(@PathVariable Long id) {
        accessGuard.requireConsole(Permission.NOTICE_MANAGE);
        return ApiResult.success(noticeService.readers(id));
    }
}
