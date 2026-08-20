/**
 * 鉴权接口定义与类型。
 * 本期 API_KEY/TOKEN 由前端本地配置（Pinia + localStorage），后端校验；
 * 签发/登录接口在二期对接用户中心后补齐。
 */

export type AuthMode = 'API_KEY' | 'TOKEN'
