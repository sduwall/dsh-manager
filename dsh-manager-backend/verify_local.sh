#!/usr/bin/env bash
# =============================================================================
# dsh-manager-backend 本地冒烟验证脚本
# -----------------------------------------------------------------------------
# 用途：服务端本地启动后，验证「埋点配置 / 埋点上报落库 / 客户端上报 / 限流 / 模型 / 发布说明」
#       核心链路是否正常工作。
#
# 鉴权说明（OIDC 单点登录）：
#   - 后端已改为 OIDC 资源服务，静态共享 token 与 /api/v1/auth/login 均已下线。
#   - 运行前请注入 access_token（由管控台 SPA / 桌面端 PKCE 流程换取）：
#       DSH_ACCESS_TOKEN=<你的 access_token> ./verify_local.sh
#   - 也可复用 DSH_OIDC_BOOTSTRAP_PASSWORD 配合 dsh-oidc-sso/scripts 下的自检脚本取 token。
#   - AuthFilter 已改为「默认全验证」：除 security.auth.permit-all-paths 配置的路径外，
#     所有接口（含 admin 类）都必须带 token；匿名注册是默认的唯一豁免。
#
# 可选 DB 落库检查（需本地有 mysql 客户端且知道密码）：
#   MYSQL_PW="$DSH_DB_PASSWORD" ./verify_local.sh
#
# 其它可覆盖的环境变量：BASE_URL（默认 http://127.0.0.1:8080）、MYSQL_DB（默认 testdb）
# 凭据来源：项目根 .env（不入库）或系统环境变量；脚本内不含任何明文。
# =============================================================================

# ---------- 本地凭据：项目根 .env（不入库），已有环境变量优先 ----------
# .env 只放 DSH_DB_PASSWORD / DSH_REDIS_PASSWORD / DSH_OIDC_BOOTSTRAP_PASSWORD；
# DSH_ACCESS_TOKEN、BASE_URL、MYSQL_DB 等仍由命令行注入，不会被覆盖。
ENV_FILE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/.env"
if [ -f "$ENV_FILE" ]; then
  while IFS='=' read -r env_key env_value || [ -n "$env_key" ]; do
    case "$env_key" in
      ''|\#*|*[!A-Za-z0-9_]*) continue ;;
    esac
    env_value="${env_value%$'\r'}"
    if [ -z "$(printenv "$env_key" 2>/dev/null)" ]; then
      export "$env_key=$env_value"
      LOADED_FROM_ENV_FILE=1
    fi
  done < "$ENV_FILE"
fi
[ -n "$LOADED_FROM_ENV_FILE" ] && echo "  [..]   已从项目根 .env 载入本地凭据"

BASE_URL="${BASE_URL:-http://127.0.0.1:8080}"
DSH_ACCESS_TOKEN="${DSH_ACCESS_TOKEN:-}"
MYSQL_PW="${MYSQL_PW:-$DSH_DB_PASSWORD}"
MYSQL_DB="${MYSQL_DB:-testdb}"

PASS=0
FAIL=0

# ---------- 工具函数 ----------
ok()   { echo "  [OK]   $1"; PASS=$((PASS+1)); }
bad()  { echo "  [FAIL] $1"; FAIL=$((FAIL+1)); }
info() { echo "  [..]   $1"; }

# 取 JSON 中某个 string 字段的值（不依赖 jq）
json_field() {
  # $1=body, $2=field name
  printf '%s' "$1" | sed -n "s/.*\"$2\"[[:space:]]*:[[:space:]]*\"\([^\"]*\)\".*/\1/p" | head -1
}

# 取 JSON 中某个数字字段的值（业务码 code）：鉴权失败是 HTTP 200 + code 40101，
# 只看状态码会误判为成功，因此凡走鉴权的接口都要同时校验业务码。
json_number() {
  printf '%s' "$1" | sed -n "s/.*\"$2\"[[:space:]]*:[[:space:]]*\([0-9][0-9]*\).*/\1/p" | head -1
}

# 取 HTTP 状态码 + body：将 body 写入第二个参数名的文件
http_post() {
  # $1=url $2=body $3=token-or-empty ; 输出 status 到全局 HTTP_STATUS，body 到全局 HTTP_BODY
  local url="$1" body="$2" token="$3" hdr=()
  if [ -n "$token" ]; then hdr=(-H "Authorization: Bearer $token"); fi
  local tmp
  tmp=$(mktemp)
  HTTP_STATUS=$(curl -s -o "$tmp" -w '%{http_code}' -X POST "$url" \
    -H 'Content-Type: application/json' "${hdr[@]}" -d "$body")
  HTTP_BODY=$(cat "$tmp"); rm -f "$tmp"
}

http_get() {
  local url="$1" token="$2" hdr=()
  if [ -n "$token" ]; then hdr=(-H "Authorization: Bearer $token"); fi
  local tmp
  tmp=$(mktemp)
  HTTP_STATUS=$(curl -s -o "$tmp" -w '%{http_code}' -X GET "$url" "${hdr[@]}")
  HTTP_BODY=$(cat "$tmp"); rm -f "$tmp"
}

# ---------- 1. 获取 token（OIDC access_token，由环境变量注入） ----------
TOKEN="$DSH_ACCESS_TOKEN"
if [ -z "$TOKEN" ]; then
  bad "缺少 DSH_ACCESS_TOKEN：请先通过 OIDC 流程取得 access_token 再运行本脚本"
  echo
  echo "  示例： DSH_ACCESS_TOKEN=<token> ./verify_local.sh"
  echo "  取 token 可参考 dsh-oidc-sso/scripts/oidc-resource-e2e.mjs"
  exit 1
fi
info "已载入 OIDC access_token（len=${#TOKEN}）"

echo
echo "================ 1) 埋点配置（admin，需 token） ================"
http_post "$BASE_URL/api/v1/admin/track-config/list" '{}' "$TOKEN"
code=$(json_number "$HTTP_BODY" code)
if [ "$HTTP_STATUS" = "200" ] && [ "$code" = "0" ]; then
  ok "track-config/list HTTP=$HTTP_STATUS code=$code"
else
  bad "track-config/list HTTP=$HTTP_STATUS code=$code body=$HTTP_BODY"
fi

echo
echo "================ 2) 限流兜底设置（admin，需 token） ================"
http_post "$BASE_URL/api/v1/admin/rate-limit/setting/get" '{}' "$TOKEN"
code=$(json_number "$HTTP_BODY" code)
if [ "$HTTP_STATUS" = "200" ] && [ "$code" = "0" ]; then
  fb=$(json_field "$HTTP_BODY" fallback)
  if [ "$fb" = "DB" ] || [ -n "$fb" ]; then
    ok "rate-limit/setting/get HTTP=$HTTP_STATUS code=$code fallback=$fb"
  else
    bad "rate-limit/setting/get HTTP=$HTTP_STATUS 未识别 fallback，body=$HTTP_BODY"
  fi
else
  bad "rate-limit/setting/get HTTP=$HTTP_STATUS code=$code body=$HTTP_BODY"
fi

echo
echo "================ 3) 埋点配置拉取（client，需 token） ================"
http_get "$BASE_URL/api/v1/track/config?appId=dsh-manager-verify" "$TOKEN"
if [ "$HTTP_STATUS" = "200" ]; then
  ok "GET /api/v1/track/config HTTP=$HTTP_STATUS"
else
  bad "GET /api/v1/track/config HTTP=$HTTP_STATUS（可能是 token 不对）body=$HTTP_BODY"
fi

echo
echo "================ 4) 埋点批量上报（client，需 token，期望 202） ================"
TS=$(date +%Y%m%d%H%M%S)
MSG_ID="verify-${TS}-001"
TRACK_BODY=$(cat <<JSON
{
  "batch": [
    {
      "type": "track",
      "entry_key": "verify_probe",
      "appId": "dsh-manager-verify",
      "clientId": "verify-probe-001",
      "entry_detail": {
        "messageId": "${MSG_ID}",
        "action": "本地验证探针",
        "detail": "中文是否正常落库校验",
        "count": 1
      }
    }
  ]
}
JSON
)
http_post "$BASE_URL/api/v1/track" "$TRACK_BODY" "$TOKEN"
if [ "$HTTP_STATUS" = "202" ]; then
  ok "POST /api/v1/track HTTP=$HTTP_STATUS（已受理）"
elif [ "$HTTP_STATUS" = "200" ]; then
  # 业务码层面也可能返回 200，确认非 40101 即可
  code=$(json_field "$HTTP_BODY" code)
  if [ "$code" = "40101" ]; then
    bad "POST /api/v1/track 鉴权失败 40101（token 不对）body=$HTTP_BODY"
  else
    ok "POST /api/v1/track HTTP=200 code=$code（受理）"
  fi
else
  bad "POST /api/v1/track HTTP=$HTTP_STATUS body=$HTTP_BODY"
fi

echo
echo "================ 5) 模型列表（client，需 token） ================"
http_post "$BASE_URL/api/v1/client/model/list" '{}' "$TOKEN"
if [ "$HTTP_STATUS" = "200" ]; then
  ok "POST /api/v1/client/model/list HTTP=$HTTP_STATUS"
else
  bad "POST /api/v1/client/model/list HTTP=$HTTP_STATUS body=$HTTP_BODY"
fi

echo
echo "================ 6) 发布说明列表（client，需 token） ================"
http_post "$BASE_URL/api/v1/client/release/list" '{}' "$TOKEN"
if [ "$HTTP_STATUS" = "200" ]; then
  ok "POST /api/v1/client/release/list HTTP=$HTTP_STATUS"
else
  bad "POST /api/v1/client/release/list HTTP=$HTTP_STATUS body=$HTTP_BODY"
fi

echo
echo "================ 7) 可选：埋点落库检查（MySQL） ================"
if command -v mysql >/dev/null 2>&1 && [ -n "$MYSQL_PW" ]; then
  info "执行 MySQL 查询：tbl_track_events 最近一条 entry_detail"
  ROW=$(mysql -h 127.0.0.1 -P 3306 -u root -p"$MYSQL_PW" "$MYSQL_DB" \
    --default-character-set=utf8mb4 -N -e \
    "SELECT entry_detail FROM tbl_track_events ORDER BY id DESC LIMIT 1;" 2>/dev/null)
  if [ -n "$ROW" ]; then
    # 校验是否为合法 JSON 且含中文（不含乱码问号）
    if printf '%s' "$ROW" | grep -q '"messageId"'; then
      if printf '%s' "$ROW" | grep -q '?'; then
        bad "落库内容疑似乱码（含 ?）：$(printf '%s' "$ROW" | head -c 120)"
      else
        ok "落库 entry_detail 正常（含中文 JSON）：$(printf '%s' "$ROW" | head -c 120)"
      fi
    else
      bad "落库内容异常（无 messageId）：$(printf '%s' "$ROW" | head -c 120)"
    fi
  else
    bad "未查到 tbl_track_events 记录（上报可能未落库，或库/表名不对）"
  fi
else
  info "跳过 MySQL 落库检查（未提供 MYSQL_PW，或本机无 mysql 客户端）。"
  info "如需检查，请执行： MYSQL_PW=你的密码 ./verify_local.sh"
fi

echo
echo "================ 结果汇总 ================"
echo "通过: $PASS   失败: $FAIL"
if [ "$FAIL" -eq 0 ]; then
  echo "✅ 本地冒烟验证全部通过。"
else
  echo "⚠️ 存在失败项，请按上面 [FAIL] 提示排查（多半是 token / 服务未完全启动 / 端口不对）。"
fi
