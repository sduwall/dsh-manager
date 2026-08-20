package com.dsh.manager.service.cache;

/**
 * 鉴权缓存服务。
 *
 * <p>Redis 启用：缓存 {@code auth:apikey:{apiKey}} → clientId（正缓存，TTL=auth-cache-ttl）
 * 与无效 Key（负缓存，短 TTL 防穿透）。
 * Redis 关闭/故障：NoOp 空实现，回退实时查询。
 */
public interface AuthCacheService {

    /**
     * 查询缓存。
     *
     * @return 缓存命中返回结果；未命中返回 {@code null}（需回查）。
     */
    AuthCacheEntry get(String apiKey);

    /** 缓存正向结果 {@code apiKey → clientId}。 */
    void put(String apiKey, String clientId);

    /** 缓存负向结果（无效 Key，短 TTL 防穿透）。 */
    void putNegative(String apiKey);

    /** 缓存条目。 */
    record AuthCacheEntry(boolean valid, String clientId) {
        public static AuthCacheEntry valid(String clientId) {
            return new AuthCacheEntry(true, clientId);
        }

        public static AuthCacheEntry invalid() {
            return new AuthCacheEntry(false, null);
        }
    }
}
