package com.dsh.manager.service.push;

/**
 * Centrifugo 密钥来源：通用配置优先，启动环境变量兜底。
 *
 * <p>单独抽成接口是为了让签发 token、发布事件和写配置文件三处共用同一份有效值，
 * 也便于单测替换，不依赖数据库。
 */
public interface CentrifugoSecretProvider {

    String apiKey();

    String hmacSecret();

    String previousHmacSecret();

    /** 旧 HMAC secret 的 Unix 秒失效时间；0 表示未设置。 */
    long previousHmacValidUntil();
}
