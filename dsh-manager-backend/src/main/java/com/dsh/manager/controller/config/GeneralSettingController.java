package com.dsh.manager.controller.config;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.config.GeneralSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 管控端「通用配置」读写接口（面向规模化）。
 *
 * <p>路径前缀 {@code /api/v1/admin/general-config}，已在 AuthFilter 中登记为受保护路径。
 * 配置值来自 tbl_dict，版本号来自 tbl_dict_version，变更历史来自 tbl_dict_his；
 * DB 是唯一权威源，Redis 只做广播唤醒与带版本的只读快照。
 * <ul>
 *   <li>GET / — 扁平 key-value；支持 If-None-Match 条件请求（304）与 ?keys= 按需取子集</li>
 *   <li>GET /version — 当前全局版本号（前端先探它，版本没变就不拉全量）</li>
 *   <li>GET /blocks/meta — 轻量块清单（配置量大时先拉它做折叠）</li>
 *   <li>GET /blocks?type=&keyword=&codes= — 全部块 / 指定块 / 关键字搜索；
 *       codes 是前端按中文显示名换算出的 code 集合，块名命中时返回整块</li>
 *   <li>PUT / — 全量保存（兼容旧调用方）</li>
 *   <li>PATCH / — 只提交脏字段（推荐，传输量最小）</li>
 *   <li>GET /changes — 行级变更历史（旧值/新值/操作人/时间）</li>
 *   <li>POST /rollback?version= — 撤销某次保存，回滚本身也追加历史</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/admin/general-config")
@RequiredArgsConstructor
public class GeneralSettingController {

    private final GeneralSettingService service;
    private final AccessGuard accessGuard;

    @GetMapping
    public ResponseEntity<ApiResult<?>> get(
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch,
            @RequestParam(required = false) String keys) {
        long version = service.currentVersion();
        String etag = "\"" + version + "\"";
        if (etag.equals(ifNoneMatch)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).header(HttpHeaders.ETAG, etag).build();
        }
        Object data;
        if (StringUtils.hasText(keys)) {
            List<String> wanted = Arrays.stream(keys.split(","))
                    .map(String::trim).filter(StringUtils::hasText).toList();
            data = wanted.isEmpty() ? service.getSettings() : service.getSettings(wanted);
        } else {
            data = service.getSettings();
        }
        return ResponseEntity.ok().header(HttpHeaders.ETAG, etag).body(ApiResult.success(data));
    }

    @GetMapping("/version")
    public ApiResult<?> version() {
        return ApiResult.success(service.currentVersion());
    }

    @GetMapping("/blocks/meta")
    public ApiResult<?> blockMeta() {
        return ApiResult.success(service.getBlockMeta());
    }

    @GetMapping("/blocks")
    public ApiResult<?> blocks(@RequestParam(required = false) String type,
                               @RequestParam(required = false) String keyword,
                               @RequestParam(required = false) String codes) {
        List<String> extras = StringUtils.hasText(codes)
                ? Arrays.stream(codes.split(",")).map(String::trim).filter(StringUtils::hasText).toList()
                : List.of();
        return ApiResult.success(service.getBlocks(type, keyword, extras));
    }

    /** 全量保存：兼容既有前端；服务端内部仍只写真正变化的行。 */
    @PutMapping
    public ApiResult<?> put(@RequestBody Map<String, String> req) {
        accessGuard.requireConsole(Permission.GENERAL_CONFIG_MANAGE);
        return save(req);
    }

    /** 增量保存：前端只提交脏字段，服务端只写变化行，且只回传这些 key 的新值。 */
    @PatchMapping
    public ApiResult<?> patch(@RequestBody Map<String, String> req) {
        accessGuard.requireConsole(Permission.GENERAL_CONFIG_MANAGE);
        try {
            service.save(req);
            return ApiResult.success(service.getSettings(req.keySet()));
        } catch (IllegalArgumentException e) {
            return ApiResult.fail(1, e.getMessage());
        } catch (Exception e) {
            log.error("[GeneralSetting] 增量保存失败 {}", req, e);
            return ApiResult.fail(1, "保存失败: " + e.getMessage());
        }
    }

    @GetMapping("/changes")
    public ApiResult<?> changes(@RequestParam(required = false) String code,
                                @RequestParam(required = false) Integer limit) {
        return ApiResult.success(service.listChanges(code, limit));
    }

    @PostMapping("/rollback")
    public ApiResult<?> rollback(@RequestParam long version) {
        accessGuard.requireConsole(Permission.GENERAL_CONFIG_MANAGE);
        try {
            return ApiResult.success(service.rollback(version));
        } catch (IllegalArgumentException e) {
            return ApiResult.fail(1, e.getMessage());
        } catch (Exception e) {
            log.error("[GeneralSetting] 回滚版本 {} 失败", version, e);
            return ApiResult.fail(1, "回滚失败: " + e.getMessage());
        }
    }

    private ApiResult<?> save(Map<String, String> req) {
        try {
            return ApiResult.success(service.save(req));
        } catch (IllegalArgumentException e) {
            return ApiResult.fail(1, e.getMessage());
        } catch (Exception e) {
            log.error("[GeneralSetting] 保存失败 {}", req, e);
            return ApiResult.fail(1, "保存失败: " + e.getMessage());
        }
    }
}
