// vite.config.ts
import { defineConfig } from "file:///Users/apple/wall/trae_work_projects/dsh-manager/dsh-manager-frontend/node_modules/vite/dist/node/index.js";
import vue from "file:///Users/apple/wall/trae_work_projects/dsh-manager/dsh-manager-frontend/node_modules/@vitejs/plugin-vue/dist/index.mjs";
import { fileURLToPath, URL as URL2 } from "node:url";
import AutoImport from "file:///Users/apple/wall/trae_work_projects/dsh-manager/dsh-manager-frontend/node_modules/unplugin-auto-import/dist/vite.js";
import Components from "file:///Users/apple/wall/trae_work_projects/dsh-manager/dsh-manager-frontend/node_modules/unplugin-vue-components/dist/vite.js";
import { ElementPlusResolver } from "file:///Users/apple/wall/trae_work_projects/dsh-manager/dsh-manager-frontend/node_modules/unplugin-vue-components/dist/resolvers.js";

// mock/capabilityMock.mjs
function hashParams(q) {
  const str = JSON.stringify(q, Object.keys(q).sort());
  let h = 0;
  for (let i = 0; i < str.length; i++) {
    h = h * 31 + str.charCodeAt(i) | 0;
  }
  return Math.abs(h);
}
function mulberry32(seed) {
  let s = seed >>> 0;
  return function rand() {
    s = s + 1831565813 >>> 0;
    let t = s;
    t = Math.imul(t ^ t >>> 15, t | 1);
    t ^= t + Math.imul(t ^ t >>> 7, t | 61);
    return ((t ^ t >>> 14) >>> 0) / 4294967296;
  };
}
var POOL = {
  PLUGIN: [
    { name: "\u5B89\u5168\u626B\u63CF", invokeBase: 1200, userBase: 198, successRate: 95 },
    { name: "\u6570\u636E\u900F\u89C6", invokeBase: 980, userBase: 882, successRate: 94.2 },
    { name: "\u4EE3\u7801\u751F\u6210", invokeBase: 850, userBase: 128, successRate: 91.1 },
    { name: "\u6587\u6863\u52A9\u624B", invokeBase: 720, userBase: 115, successRate: 86.5 },
    { name: "\u56FE\u8868\u7ED8\u5236", invokeBase: 640, userBase: 256, successRate: 91.4 },
    { name: "\u7FFB\u8BD1", invokeBase: 510, userBase: 343, successRate: 89 },
    { name: "OCR\u8BC6\u522B", invokeBase: 430, userBase: 534, successRate: 78.5 },
    { name: "\u75C5\u53F2", invokeBase: 360, userBase: 45, successRate: 82.3 },
    { name: "\u90AE\u4EF6", invokeBase: 290, userBase: 0, successRate: 90.1 },
    { name: "\u65E5\u5386", invokeBase: 210, userBase: 28, successRate: 85.7 },
    { name: "\u6570\u636E\u5907\u4EFD", invokeBase: 180, userBase: 22, successRate: 88.4 },
    { name: "\u65E5\u5FD7\u5206\u6790", invokeBase: 150, userBase: 18, successRate: 79.3 }
  ],
  SKILL: [
    { name: "\u6570\u636E\u5206\u6790", invokeBase: 1500, userBase: 180, successRate: 94.5 },
    { name: "\u6587\u6848\u5199\u4F5C", invokeBase: 1320, userBase: 165, successRate: 92.7 },
    { name: "\u4EE3\u7801\u5BA1\u67E5", invokeBase: 1100, userBase: 412, successRate: 96.1 },
    { name: "\u62A5\u8868\u751F\u6210", invokeBase: 980, userBase: 88, successRate: 88.9 },
    { name: "PPT\u5236\u4F5C", invokeBase: 820, userBase: 98, successRate: 90.2 },
    { name: "\u4F1A\u8BAE\u7EAA\u8981", invokeBase: 720, userBase: 142, successRate: 84.3 },
    { name: "\u7FFB\u8BD1", invokeBase: 620, userBase: 345, successRate: 89 },
    { name: "\u641C\u7D22", invokeBase: 520, userBase: 76, successRate: 91.5 },
    { name: "\u77E5\u8BC6\u5E93", invokeBase: 430, userBase: 0, successRate: 87.8 },
    { name: "\u95EE\u7B54", invokeBase: 340, userBase: 34, successRate: 83.2 },
    { name: "\u6587\u6863\u6458\u8981", invokeBase: 300, userBase: 298, successRate: 72.3 },
    { name: "\u4EE3\u7801\u8865\u5168", invokeBase: 260, userBase: 56, successRate: 94.5 }
  ]
};
function jitter(rand, base, scope) {
  return Math.round(base + (rand() - 0.5) * scope * base);
}
function makeDetailRows(type, q) {
  const seed = hashParams(q);
  const rand = mulberry32(seed);
  return POOL[type].filter((row) => !q.name || row.name.includes(q.name)).map((row) => ({
    name: row.name,
    type,
    invokeCount: Math.max(1, jitter(rand, row.invokeBase, 0.15)),
    userCount: row.userBase === 0 ? null : Math.max(1, jitter(rand, row.userBase, 0.2)),
    useRatio: Math.min(100, Math.max(40, +(jitter(rand, row.successRate, 0.05) / 10).toFixed(1)))
  }));
}
function makeOverview(type, q) {
  const seed = hashParams(q);
  const rand = mulberry32(seed);
  const total = (type === "PLUGIN" ? 32 : 22) + Math.floor(rand() * 5);
  const installCount = (type === "PLUGIN" ? 4280 : 2180) + Math.floor(rand() * 800);
  const invokeCount = (type === "PLUGIN" ? 1284502 : 984320) + Math.floor(rand() * 5e4);
  const useRatio = type === "PLUGIN" ? 92.4 : 88.7;
  return {
    type,
    count: total,
    installCount,
    invokeCount,
    useRatio,
    weekRatio: +(rand() * 10 - 2).toFixed(1),
    installWeekRatio: +(rand() * 12 + 4).toFixed(1),
    invokeWeekRatio: +(rand() * 20 + 5).toFixed(1),
    useRatioWeekRatio: +(rand() * 10 - 7).toFixed(1)
  };
}
function makeTop(type, q) {
  const rows = makeDetailRows(type, q);
  const sorted = [...rows].sort((a, b) => {
    if (q.metric === "userCount") return b.userCount - a.userCount;
    return b.invokeCount - a.invokeCount;
  });
  return sorted.slice(0, 10).map((r, i) => ({
    rank: i + 1,
    name: r.name,
    type,
    invokeCount: r.invokeCount,
    userCount: r.userCount ?? 0
  }));
}
function makeInstallTrend(type, q) {
  const seed = hashParams({ type, ...q });
  const rand = mulberry32(seed);
  const days = q.rangeDays === "90" ? 90 : q.rangeDays === "30" ? 30 : 7;
  const items = [];
  let prev = 10;
  for (let i = days - 1; i >= 0; i--) {
    const d = /* @__PURE__ */ new Date();
    d.setDate(d.getDate() - i);
    const value = Math.max(5, Math.round(prev + (rand() - 0.4) * 6));
    const growth = prev === 0 ? 0 : +((value - prev) / prev * 100).toFixed(1);
    items.push({
      date: `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`,
      installCount: value,
      installGrowth: growth
    });
    prev = value;
  }
  return items;
}
function makeInvokeTrend(type, q) {
  const seed = hashParams({ type, type_2: "invoke", ...q });
  const rand = mulberry32(seed);
  const days = q.rangeDays === "90" ? 90 : q.rangeDays === "30" ? 30 : 7;
  const items = [];
  let invPrev = 800;
  let userPrev = 50;
  for (let i = days - 1; i >= 0; i--) {
    const d = /* @__PURE__ */ new Date();
    d.setDate(d.getDate() - i);
    const invoke = Math.max(100, Math.round(invPrev + (rand() - 0.5) * 300));
    const user = Math.max(5, Math.round(userPrev + (rand() - 0.5) * 20));
    items.push({
      date: `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`,
      invokeCount: invoke,
      userCount: user
    });
    invPrev = invoke;
    userPrev = user;
  }
  return items;
}
function makeDistributionDist() {
  return [
    { label: "0-5 \u4E2A", userCount: 120, installCount: 240 },
    { label: "6-10 \u4E2A", userCount: 85, installCount: 680 },
    { label: "11-15 \u4E2A", userCount: 52, installCount: 676 },
    { label: "16-20 \u4E2A", userCount: 28, installCount: 504 },
    { label: "21-25 \u4E2A", userCount: 12, installCount: 276 },
    { label: "26\u4EE5\u4E0A", userCount: 6, installCount: 192 }
  ];
}
function makeDistributionTrend(type, q) {
  const seed = hashParams({ type, mode: "distribution_trend", ...q });
  const rand = mulberry32(seed);
  const days = q.rangeDays === "90" ? 90 : q.rangeDays === "30" ? 30 : 7;
  const items = [];
  let userPrev = (type === "PLUGIN" ? 22 : 18) + Math.floor(rand() * 4);
  for (let i = days - 1; i >= 0; i--) {
    const d = /* @__PURE__ */ new Date();
    d.setDate(d.getDate() - i);
    const userCount = Math.max(2, Math.round(userPrev + (rand() - 0.45) * 5));
    const avgPerUser = i % 7 < 3 ? 1.4 : 2.6;
    const installCount = Math.round(userCount * avgPerUser);
    items.push({
      label: `${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`,
      userCount,
      installCount
    });
    userPrev = userCount;
  }
  return items;
}
function makeDetail(type, q) {
  const rows = makeDetailRows(type, q);
  const sortBy = q.sortBy || "invokeCount";
  const dir = (q.sortDir || "desc") === "asc" ? 1 : -1;
  rows.sort((a, b) => {
    const av = sortBy === "useRatio" ? a.useRatio : a.invokeCount;
    const bv = sortBy === "useRatio" ? b.useRatio : b.invokeCount;
    return (av - bv) * dir;
  });
  const page = Number(q.page || 1);
  const size = Number(q.size || 20);
  const total = rows.length;
  const list = rows.slice((page - 1) * size, (page - 1) * size + size);
  return { list, total, page, size };
}
function makeDetailByName(type, q) {
  const all = makeDetailRows(type, q);
  const row = all.find((r) => r.name === q.name) || all[0];
  if (!row) return null;
  const seed = hashParams({ type, name: q.name, ...q });
  const rand = mulberry32(seed);
  const days = q.rangeDays === "90" ? 90 : q.rangeDays === "30" ? 30 : 7;
  const daily = [];
  let inv = row.invokeCount / Math.max(1, days);
  let user = (row.userCount || 0) / Math.max(1, days);
  for (let i = days - 1; i >= 0; i--) {
    const d = /* @__PURE__ */ new Date();
    d.setDate(d.getDate() - i);
    const invJitter = Math.max(1, Math.round(inv * (0.7 + rand() * 0.6)));
    const userJitter = Math.max(0, Math.round(user * (0.7 + rand() * 0.6)));
    daily.push({
      date: `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`,
      invokeCount: invJitter,
      userCount: userJitter
    });
  }
  const recent = /* @__PURE__ */ new Date();
  recent.setHours(recent.getHours() - Math.floor(rand() * 60));
  return {
    ...row,
    daily,
    recentActiveTime: recent.toISOString(),
    description: `${row.name}\uFF1A\u672C${type === "PLUGIN" ? "\u63D2\u4EF6" : "\u6280\u80FD"}\u7528\u4E8E\u65E5\u5E38\u8FD0\u8425\uFF0C\u8C03\u7528\u91CF\u8F83\u9AD8\uFF0C\u5EFA\u8BAE\u6301\u7EED\u5173\u6CE8\u6210\u529F\u7387\u6307\u6807\u3002`
  };
}
var capabilityMock = {
  "/v1/capability/overview": (q) => ({
    code: 0,
    message: "OK",
    data: makeOverview(q.type || "PLUGIN", q)
  }),
  "/v1/capability/top": (q) => ({
    code: 0,
    message: "OK",
    data: { metric: q.metric || "invokeCount", items: makeTop(q.type || "PLUGIN", q) }
  }),
  "/v1/capability/trend/install": (q) => ({
    code: 0,
    message: "OK",
    data: { metric: q.metric || "installGrowth", items: makeInstallTrend(q.type || "PLUGIN", q) }
  }),
  "/v1/capability/trend/invoke": (q) => ({
    code: 0,
    message: "OK",
    data: { items: makeInvokeTrend(q.type || "PLUGIN", q) }
  }),
  "/v1/capability/distribution": (q) => {
    const metric = q.metric || "INSTALL_DIST";
    return {
      code: 0,
      message: "OK",
      data: {
        metric,
        buckets: metric === "INSTALL_DIST" ? makeDistributionDist() : makeDistributionTrend(q.type || "PLUGIN", q)
      }
    };
  },
  "/v1/capability/detail": (q) => {
    const r = makeDetail(q.type || "PLUGIN", q);
    return { code: 0, message: "OK", data: r };
  },
  "/v1/capability/detail/by-name": (q) => {
    const r = makeDetailByName(q.type || "PLUGIN", q);
    if (!r) return { code: 1001, message: "\u672A\u627E\u5230", data: null };
    return { code: 0, message: "OK", data: r };
  },
  "/v1/capability/tenants": () => ({
    code: 0,
    message: "OK",
    data: {
      list: [
        { id: "", name: "\u5168\u90E8\u79DF\u6237" },
        { id: "t_001", name: "\u793A\u4F8B\u79DF\u6237A" },
        { id: "t_002", name: "\u793A\u4F8B\u79DF\u6237B" }
      ]
    }
  })
};
var CAPABILITY_MOCK_PATHS = Object.keys(capabilityMock);

// vite.config.ts
var __vite_injected_original_import_meta_url = "file:///Users/apple/wall/trae_work_projects/dsh-manager/dsh-manager-frontend/vite.config.ts";
var MOCK_ENABLED = process.env.VITE_DISABLE_CAPABILITY_MOCK !== "1";
function capabilityMockMiddleware() {
  return (req, res, next) => {
    if (!req.url || !MOCK_ENABLED) return next();
    const pathname = req.url.split("?")[0];
    const path = pathname.replace(/^\/api/, "");
    const handler = CAPABILITY_MOCK_PATHS.find((p) => path === p);
    if (!handler) return next();
    const q = {};
    const u = new URL2(req.url, "http://localhost");
    u.searchParams.forEach((v, k) => {
      q[k] = v;
    });
    const body = capabilityMock[handler](q);
    const json = JSON.stringify(body);
    console.log(`[MOCK capability] ${handler} q=${JSON.stringify(q)}`);
    res.statusCode = 200;
    res.setHeader("Content-Type", "application/json; charset=utf-8");
    res.setHeader("Access-Control-Allow-Origin", "*");
    res.end(json);
  };
}
var vite_config_default = defineConfig({
  plugins: [
    vue(),
    // Element Plus 按需引入
    AutoImport({
      resolvers: [ElementPlusResolver()]
    }),
    Components({
      resolvers: [ElementPlusResolver()]
    }),
    {
      // 注册 mock 中间件到 dev server 中，比 server.proxy 优先级更高
      name: "dsh-capability-mock",
      configureServer(server) {
        server.middlewares.use(capabilityMockMiddleware());
      }
    }
  ],
  resolve: {
    alias: {
      "@": fileURLToPath(new URL2("./src", __vite_injected_original_import_meta_url))
    }
  },
  server: {
    port: 5173,
    proxy: {
      // 开发期代理 /api → 后端，避免跨域
      "/api": {
        target: "http://localhost:8080",
        changeOrigin: true
      }
    }
  },
  build: {
    // 分包：图表库与框架分离，优化首屏
    rollupOptions: {
      output: {
        manualChunks: {
          "vue-vendor": ["vue", "vue-router", "pinia", "axios"],
          "element-plus": ["element-plus"],
          echarts: ["echarts"]
        }
      }
    }
  }
});
export {
  vite_config_default as default
};
//# sourceMappingURL=data:application/json;base64,ewogICJ2ZXJzaW9uIjogMywKICAic291cmNlcyI6IFsidml0ZS5jb25maWcudHMiLCAibW9jay9jYXBhYmlsaXR5TW9jay5tanMiXSwKICAic291cmNlc0NvbnRlbnQiOiBbImNvbnN0IF9fdml0ZV9pbmplY3RlZF9vcmlnaW5hbF9kaXJuYW1lID0gXCIvVXNlcnMvYXBwbGUvd2FsbC90cmFlX3dvcmtfcHJvamVjdHMvZHNoLW1hbmFnZXIvZHNoLW1hbmFnZXItZnJvbnRlbmRcIjtjb25zdCBfX3ZpdGVfaW5qZWN0ZWRfb3JpZ2luYWxfZmlsZW5hbWUgPSBcIi9Vc2Vycy9hcHBsZS93YWxsL3RyYWVfd29ya19wcm9qZWN0cy9kc2gtbWFuYWdlci9kc2gtbWFuYWdlci1mcm9udGVuZC92aXRlLmNvbmZpZy50c1wiO2NvbnN0IF9fdml0ZV9pbmplY3RlZF9vcmlnaW5hbF9pbXBvcnRfbWV0YV91cmwgPSBcImZpbGU6Ly8vVXNlcnMvYXBwbGUvd2FsbC90cmFlX3dvcmtfcHJvamVjdHMvZHNoLW1hbmFnZXIvZHNoLW1hbmFnZXItZnJvbnRlbmQvdml0ZS5jb25maWcudHNcIjtpbXBvcnQgeyBkZWZpbmVDb25maWcgfSBmcm9tICd2aXRlJ1xuaW1wb3J0IHZ1ZSBmcm9tICdAdml0ZWpzL3BsdWdpbi12dWUnXG5pbXBvcnQgeyBmaWxlVVJMVG9QYXRoLCBVUkwgfSBmcm9tICdub2RlOnVybCdcbmltcG9ydCBBdXRvSW1wb3J0IGZyb20gJ3VucGx1Z2luLWF1dG8taW1wb3J0L3ZpdGUnXG5pbXBvcnQgQ29tcG9uZW50cyBmcm9tICd1bnBsdWdpbi12dWUtY29tcG9uZW50cy92aXRlJ1xuaW1wb3J0IHsgRWxlbWVudFBsdXNSZXNvbHZlciB9IGZyb20gJ3VucGx1Z2luLXZ1ZS1jb21wb25lbnRzL3Jlc29sdmVycydcbmltcG9ydCB7IGNhcGFiaWxpdHlNb2NrLCBDQVBBQklMSVRZX01PQ0tfUEFUSFMgfSBmcm9tICcuL21vY2svY2FwYWJpbGl0eU1vY2subWpzJ1xuXG4vKipcbiAqIFx1NUYwMFx1NTNEMVx1NzNBRlx1NTg4MyBtb2NrIFx1NUYwMFx1NTE3M1xuICogIC0gdHJ1ZSAgOiBcdTU0N0RcdTRFMkQgL2FwaS92MS9jYXBhYmlsaXR5LyoqIFx1NzY4NFx1OEJGN1x1NkM0Mlx1NzUzMVx1NTI0RFx1N0FFRiBtb2NrIFx1NjNBNVx1N0JBMVx1RkYwOFx1OUVEOFx1OEJBNFx1RkYwQ1x1NEZCRlx1NEU4RVx1NTQwRVx1N0FFRlx1NjcyQVx1NUMzMVx1N0VFQVx1NjVGNlx1NTI0RFx1N0FFRlx1NUYwMFx1NTNEMVx1RkYwOVxuICogIC0gZmFsc2UgOiBcdTUxNzNcdTk1RUQgbW9ja1x1RkYwQ1x1OEJGN1x1NkM0Mlx1NzZGNFx1NjNBNVx1OEQ3MCBzZXJ2ZXIucHJveHkgXHUyMTkyIFx1NTQwRVx1N0FFRlxuICpcbiAqIFx1NTQwRVx1N0FFRlx1NjMwOSBtb2NrL2NhcGFiaWxpdHlNb2NrLm1qcyBcdTRFMkRcdTZDRThcdTkxQ0FcdTc2ODRcdTU5NTFcdTdFQTZcdTVCOUVcdTczQjBcdTVCOENcdTYyMTBcdTU0MEVcdUZGMENcdTUzRUZcdTkwMUFcdThGQzdcdTczQUZcdTU4ODNcdTUzRDhcdTkxQ0ZcdTUxNzNcdTk1RURcdUZGMUFcbiAqICAgVklURV9ESVNBQkxFX0NBUEFCSUxJVFlfTU9DSz0xIG5wbSBydW4gZGV2XG4gKi9cbmNvbnN0IE1PQ0tfRU5BQkxFRCA9IHByb2Nlc3MuZW52LlZJVEVfRElTQUJMRV9DQVBBQklMSVRZX01PQ0sgIT09ICcxJ1xuXG4vKiogdml0ZSBcdTRFMkRcdTk1RjRcdTRFRjZcdUZGMUFcdTYyRTZcdTYyMkFcdTgwRkRcdTUyOUJcdTUyMDZcdTY3OTBcdTc2RjhcdTUxNzNcdTYzQTVcdTUzRTNcdUZGMENcdThGRDRcdTU2REVcdTdCMjZcdTU0MDhcdTU5NTFcdTdFQTZcdTc2ODQgSlNPTiAqL1xuZnVuY3Rpb24gY2FwYWJpbGl0eU1vY2tNaWRkbGV3YXJlKCkge1xuICByZXR1cm4gKHJlcSwgcmVzLCBuZXh0KSA9PiB7XG4gICAgaWYgKCFyZXEudXJsIHx8ICFNT0NLX0VOQUJMRUQpIHJldHVybiBuZXh0KClcbiAgICBjb25zdCBwYXRobmFtZSA9IHJlcS51cmwuc3BsaXQoJz8nKVswXVxuICAgIGNvbnN0IHBhdGggPSBwYXRobmFtZS5yZXBsYWNlKC9eXFwvYXBpLywgJycpXG4gICAgY29uc3QgaGFuZGxlciA9IENBUEFCSUxJVFlfTU9DS19QQVRIUy5maW5kKChwKSA9PiBwYXRoID09PSBwKVxuICAgIGlmICghaGFuZGxlcikgcmV0dXJuIG5leHQoKVxuXG4gICAgY29uc3QgcSA9IHt9XG4gICAgY29uc3QgdSA9IG5ldyBVUkwocmVxLnVybCwgJ2h0dHA6Ly9sb2NhbGhvc3QnKVxuICAgIHUuc2VhcmNoUGFyYW1zLmZvckVhY2goKHYsIGspID0+IHtcbiAgICAgIHFba10gPSB2XG4gICAgfSlcblxuICAgIGNvbnN0IGJvZHkgPSBjYXBhYmlsaXR5TW9ja1toYW5kbGVyXShxKVxuICAgIGNvbnN0IGpzb24gPSBKU09OLnN0cmluZ2lmeShib2R5KVxuICAgIC8vIFx1N0I4MFx1NkQwMVx1NzY4NFx1NjNBN1x1NTIzNlx1NTNGMFx1NjNEMFx1NzkzQVx1RkYwQ1x1NjVCOVx1NEZCRlx1NUI5QVx1NEY0RFx1NTRFQVx1NEU5Qlx1OEJGN1x1NkM0Mlx1OEQ3MFx1NEU4NiBtb2NrXG4gICAgLy8gZXNsaW50LWRpc2FibGUtbmV4dC1saW5lIG5vLWNvbnNvbGVcbiAgICBjb25zb2xlLmxvZyhgW01PQ0sgY2FwYWJpbGl0eV0gJHtoYW5kbGVyfSBxPSR7SlNPTi5zdHJpbmdpZnkocSl9YClcbiAgICByZXMuc3RhdHVzQ29kZSA9IDIwMFxuICAgIHJlcy5zZXRIZWFkZXIoJ0NvbnRlbnQtVHlwZScsICdhcHBsaWNhdGlvbi9qc29uOyBjaGFyc2V0PXV0Zi04JylcbiAgICByZXMuc2V0SGVhZGVyKCdBY2Nlc3MtQ29udHJvbC1BbGxvdy1PcmlnaW4nLCAnKicpXG4gICAgcmVzLmVuZChqc29uKVxuICB9XG59XG5cbi8vIGh0dHBzOi8vdml0ZWpzLmRldi9jb25maWcvXG5leHBvcnQgZGVmYXVsdCBkZWZpbmVDb25maWcoe1xuICBwbHVnaW5zOiBbXG4gICAgdnVlKCksXG4gICAgLy8gRWxlbWVudCBQbHVzIFx1NjMwOVx1OTcwMFx1NUYxNVx1NTE2NVxuICAgIEF1dG9JbXBvcnQoe1xuICAgICAgcmVzb2x2ZXJzOiBbRWxlbWVudFBsdXNSZXNvbHZlcigpXSxcbiAgICB9KSxcbiAgICBDb21wb25lbnRzKHtcbiAgICAgIHJlc29sdmVyczogW0VsZW1lbnRQbHVzUmVzb2x2ZXIoKV0sXG4gICAgfSksXG4gICAge1xuICAgICAgLy8gXHU2Q0U4XHU1MThDIG1vY2sgXHU0RTJEXHU5NUY0XHU0RUY2XHU1MjMwIGRldiBzZXJ2ZXIgXHU0RTJEXHVGRjBDXHU2QkQ0IHNlcnZlci5wcm94eSBcdTRGMThcdTUxNDhcdTdFQTdcdTY2RjRcdTlBRDhcbiAgICAgIG5hbWU6ICdkc2gtY2FwYWJpbGl0eS1tb2NrJyxcbiAgICAgIGNvbmZpZ3VyZVNlcnZlcihzZXJ2ZXIpIHtcbiAgICAgICAgc2VydmVyLm1pZGRsZXdhcmVzLnVzZShjYXBhYmlsaXR5TW9ja01pZGRsZXdhcmUoKSlcbiAgICAgIH0sXG4gICAgfSxcbiAgXSxcbiAgcmVzb2x2ZToge1xuICAgIGFsaWFzOiB7XG4gICAgICAnQCc6IGZpbGVVUkxUb1BhdGgobmV3IFVSTCgnLi9zcmMnLCBpbXBvcnQubWV0YS51cmwpKSxcbiAgICB9LFxuICB9LFxuICBzZXJ2ZXI6IHtcbiAgICBwb3J0OiA1MTczLFxuICAgIHByb3h5OiB7XG4gICAgICAvLyBcdTVGMDBcdTUzRDFcdTY3MUZcdTRFRTNcdTc0MDYgL2FwaSBcdTIxOTIgXHU1NDBFXHU3QUVGXHVGRjBDXHU5MDdGXHU1MTREXHU4REU4XHU1N0RGXG4gICAgICAnL2FwaSc6IHtcbiAgICAgICAgdGFyZ2V0OiAnaHR0cDovL2xvY2FsaG9zdDo4MDgwJyxcbiAgICAgICAgY2hhbmdlT3JpZ2luOiB0cnVlLFxuICAgICAgfSxcbiAgICB9LFxuICB9LFxuICBidWlsZDoge1xuICAgIC8vIFx1NTIwNlx1NTMwNVx1RkYxQVx1NTZGRVx1ODg2OFx1NUU5M1x1NEUwRVx1Njg0Nlx1NjdCNlx1NTIwNlx1NzlCQlx1RkYwQ1x1NEYxOFx1NTMxNlx1OTk5Nlx1NUM0RlxuICAgIHJvbGx1cE9wdGlvbnM6IHtcbiAgICAgIG91dHB1dDoge1xuICAgICAgICBtYW51YWxDaHVua3M6IHtcbiAgICAgICAgICAndnVlLXZlbmRvcic6IFsndnVlJywgJ3Z1ZS1yb3V0ZXInLCAncGluaWEnLCAnYXhpb3MnXSxcbiAgICAgICAgICAnZWxlbWVudC1wbHVzJzogWydlbGVtZW50LXBsdXMnXSxcbiAgICAgICAgICBlY2hhcnRzOiBbJ2VjaGFydHMnXSxcbiAgICAgICAgfSxcbiAgICAgIH0sXG4gICAgfSxcbiAgfSxcbn0pXG4iLCAiY29uc3QgX192aXRlX2luamVjdGVkX29yaWdpbmFsX2Rpcm5hbWUgPSBcIi9Vc2Vycy9hcHBsZS93YWxsL3RyYWVfd29ya19wcm9qZWN0cy9kc2gtbWFuYWdlci9kc2gtbWFuYWdlci1mcm9udGVuZC9tb2NrXCI7Y29uc3QgX192aXRlX2luamVjdGVkX29yaWdpbmFsX2ZpbGVuYW1lID0gXCIvVXNlcnMvYXBwbGUvd2FsbC90cmFlX3dvcmtfcHJvamVjdHMvZHNoLW1hbmFnZXIvZHNoLW1hbmFnZXItZnJvbnRlbmQvbW9jay9jYXBhYmlsaXR5TW9jay5tanNcIjtjb25zdCBfX3ZpdGVfaW5qZWN0ZWRfb3JpZ2luYWxfaW1wb3J0X21ldGFfdXJsID0gXCJmaWxlOi8vL1VzZXJzL2FwcGxlL3dhbGwvdHJhZV93b3JrX3Byb2plY3RzL2RzaC1tYW5hZ2VyL2RzaC1tYW5hZ2VyLWZyb250ZW5kL21vY2svY2FwYWJpbGl0eU1vY2subWpzXCI7Ly8gLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tXG4vLyBcdTgwRkRcdTUyOUJcdTc1MUZcdTYwMDFcdTUyMDZcdTY3OTBcdUZGMDhcdTYzRDJcdTRFRjYgLyBcdTYyODBcdTgwRkRcdUZGMDlcdTAwQjcgXHU1MjREXHU3QUVGIGRldiBcdTczQUZcdTU4ODMgbW9jayBcdTY1NzBcdTYzNkVcdTc1MUZcdTYyMTBcbi8vIC0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLVxuLy8gXHU3NTI4XHU5MDE0XHVGRjFBXHU1NzI4IHZpdGUgZGV2IHNlcnZlciBcdTRFMkRcdTYyRTZcdTYyMkEgL2FwaS92MS9jYXBhYmlsaXR5LyoqIFx1OERFRlx1NUY4NFx1RkYwQ1xuLy8gICAgICAgXHU4RkQ0XHU1NkRFXHU3QjI2XHU1NDA4XHU1OTUxXHU3RUE2XHU3Njg0IEpTT05cdUZGMENcdTY1QjlcdTRGQkZcdTUyNERcdTdBRUZcdTcyRUNcdTdBQ0JcdTVGMDBcdTUzRDFcdUZGMUJcdTU0MEVcdTdBRUZcdTYzMDlcdTU0MENcdTU5NTFcdTdFQTZcdTVCOUVcdTczQjBcdTU0MEVcdUZGMENcbi8vICAgICAgIFx1NEVDNVx1OTcwMFx1NTE3M1x1OTVFRFx1NjcyQ1x1NEUyRFx1OTVGNFx1NEVGNlx1RkYwOFx1OEJFNlx1ODlDMSB2aXRlLmNvbmZpZy50cyBcdTRFMkRcdTc2ODRcdTVGMDBcdTUxNzNcdUZGMDlcdUZGMENcdThCRjdcdTZDNDJcdTVDMDZcdThENzBcdTc3MUZcdTVCOUVcdTRFRTNcdTc0MDZcdTMwMDJcbi8vXG4vLyBcdTY1NzBcdTYzNkVcdTdCNTZcdTc1NjVcdUZGMUFcdTRGN0ZcdTc1MjhcdTc4NkVcdTVCOUFcdTYwMjdcdTRGMkFcdTk2OEZcdTY3M0FcdUZGMDhcdTU3RkFcdTRFOEVcdTUzQzJcdTY1NzAgaGFzaFx1RkYwOSsgXHU5NzU5XHU2MDAxXHU3OUNEXHU1QjUwXHVGRjBDXG4vLyAgICAgICAgICBcdTU0MENcdTRFMDBcdTdCNUJcdTkwMDlcdTY3NjFcdTRFRjZcdTU3MjhcdTU5MUFcdTZCMjFcdThDMDNcdTc1MjhcdTRFMkRcdTYyRkZcdTUyMzBcdTdBMzNcdTVCOUFcdTdFRDNcdTY3OUNcdUZGMENcdTkwN0ZcdTUxNERcdTZCQ0ZcdTZCMjFcdTUyMzdcdTY1QjBcdTkwRkRcdThERjNcdTUzRDhcdTMwMDJcbi8vIC0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLS0tLVxuXG4vKiogXHU2MjhBIHF1ZXJ5IFx1NUI1N1x1N0IyNlx1NEUzMlx1OEY2Q1x1NjIxMFx1N0EzM1x1NUI5QVx1NzY4NCBoYXNoXHVGRjA4XHU3NTI4XHU0RThFXHU3OUNEXHU1QjUwXHVGRjA5ICovXG5mdW5jdGlvbiBoYXNoUGFyYW1zKHEpIHtcbiAgY29uc3Qgc3RyID0gSlNPTi5zdHJpbmdpZnkocSwgT2JqZWN0LmtleXMocSkuc29ydCgpKVxuICBsZXQgaCA9IDBcbiAgZm9yIChsZXQgaSA9IDA7IGkgPCBzdHIubGVuZ3RoOyBpKyspIHtcbiAgICBoID0gKGggKiAzMSArIHN0ci5jaGFyQ29kZUF0KGkpKSB8IDBcbiAgfVxuICByZXR1cm4gTWF0aC5hYnMoaClcbn1cblxuLyoqIG11bGJlcnJ5MzIgLSAzMiBcdTRGNERcdTc5Q0RcdTVCNTBcdTRGMkFcdTk2OEZcdTY3M0EgKi9cbmZ1bmN0aW9uIG11bGJlcnJ5MzIoc2VlZCkge1xuICBsZXQgcyA9IHNlZWQgPj4+IDBcbiAgcmV0dXJuIGZ1bmN0aW9uIHJhbmQoKSB7XG4gICAgcyA9IChzICsgMHg2ZDJiNzlmNSkgPj4+IDBcbiAgICBsZXQgdCA9IHNcbiAgICB0ID0gTWF0aC5pbXVsKHQgXiAodCA+Pj4gMTUpLCB0IHwgMSlcbiAgICB0IF49IHQgKyBNYXRoLmltdWwodCBeICh0ID4+PiA3KSwgdCB8IDYxKVxuICAgIHJldHVybiAoKHQgXiAodCA+Pj4gMTQpKSA+Pj4gMCkgLyA0Mjk0OTY3Mjk2XG4gIH1cbn1cblxuLyoqIFx1ODlFM1x1Njc5MCBxdWVyeVx1RkYxQVVSTFNlYXJjaFBhcmFtcyBcdThGNkNcdTY2NkVcdTkwMUFcdTVCRjlcdThDNjFcdUZGMDhcdTUzQkJcdTdBN0FcdTUwM0NcdUZGMDkgKi9cbmZ1bmN0aW9uIHBhcnNlUXVlcnkocmVxVXJsKSB7XG4gIGNvbnN0IHUgPSBuZXcgVVJMKHJlcVVybCwgJ2h0dHA6Ly9sb2NhbGhvc3QnKVxuICBjb25zdCBvYmogPSB7fVxuICB1LnNlYXJjaFBhcmFtcy5mb3JFYWNoKCh2LCBrKSA9PiB7XG4gICAgb2JqW2tdID0gdlxuICB9KVxuICByZXR1cm4gb2JqXG59XG5cbi8qKiBcdTUxNzFcdTRFQUJcdTc5Q0RcdTVCNTBcdTVCNTdcdTUxNzhcdUZGMUFcdTZCQ0ZcdTRFMkEgdHlwZSBcdTRFMDBcdTRFRkRcdTU5MjdcdTZDNjBcdTVCNTAgKi9cbmNvbnN0IFBPT0wgPSB7XG4gIFBMVUdJTjogW1xuICAgIHsgbmFtZTogJ1x1NUI4OVx1NTE2OFx1NjI2Qlx1NjNDRicsIGludm9rZUJhc2U6IDEyMDAsIHVzZXJCYXNlOiAxOTgsIHN1Y2Nlc3NSYXRlOiA5NSB9LFxuICAgIHsgbmFtZTogJ1x1NjU3MFx1NjM2RVx1OTAwRlx1ODlDNicsIGludm9rZUJhc2U6IDk4MCwgdXNlckJhc2U6IDg4Miwgc3VjY2Vzc1JhdGU6IDk0LjIgfSxcbiAgICB7IG5hbWU6ICdcdTRFRTNcdTc4MDFcdTc1MUZcdTYyMTAnLCBpbnZva2VCYXNlOiA4NTAsIHVzZXJCYXNlOiAxMjgsIHN1Y2Nlc3NSYXRlOiA5MS4xIH0sXG4gICAgeyBuYW1lOiAnXHU2NTg3XHU2ODYzXHU1MkE5XHU2MjRCJywgaW52b2tlQmFzZTogNzIwLCB1c2VyQmFzZTogMTE1LCBzdWNjZXNzUmF0ZTogODYuNSB9LFxuICAgIHsgbmFtZTogJ1x1NTZGRVx1ODg2OFx1N0VEOFx1NTIzNicsIGludm9rZUJhc2U6IDY0MCwgdXNlckJhc2U6IDI1Niwgc3VjY2Vzc1JhdGU6IDkxLjQgfSxcbiAgICB7IG5hbWU6ICdcdTdGRkJcdThCRDEnLCBpbnZva2VCYXNlOiA1MTAsIHVzZXJCYXNlOiAzNDMsIHN1Y2Nlc3NSYXRlOiA4OSB9LFxuICAgIHsgbmFtZTogJ09DUlx1OEJDNlx1NTIyQicsIGludm9rZUJhc2U6IDQzMCwgdXNlckJhc2U6IDUzNCwgc3VjY2Vzc1JhdGU6IDc4LjUgfSxcbiAgICB7IG5hbWU6ICdcdTc1QzVcdTUzRjInLCBpbnZva2VCYXNlOiAzNjAsIHVzZXJCYXNlOiA0NSwgc3VjY2Vzc1JhdGU6IDgyLjMgfSxcbiAgICB7IG5hbWU6ICdcdTkwQUVcdTRFRjYnLCBpbnZva2VCYXNlOiAyOTAsIHVzZXJCYXNlOiAwLCBzdWNjZXNzUmF0ZTogOTAuMSB9LFxuICAgIHsgbmFtZTogJ1x1NjVFNVx1NTM4NicsIGludm9rZUJhc2U6IDIxMCwgdXNlckJhc2U6IDI4LCBzdWNjZXNzUmF0ZTogODUuNyB9LFxuICAgIHsgbmFtZTogJ1x1NjU3MFx1NjM2RVx1NTkwN1x1NEVGRCcsIGludm9rZUJhc2U6IDE4MCwgdXNlckJhc2U6IDIyLCBzdWNjZXNzUmF0ZTogODguNCB9LFxuICAgIHsgbmFtZTogJ1x1NjVFNVx1NUZEN1x1NTIwNlx1Njc5MCcsIGludm9rZUJhc2U6IDE1MCwgdXNlckJhc2U6IDE4LCBzdWNjZXNzUmF0ZTogNzkuMyB9LFxuICBdLFxuICBTS0lMTDogW1xuICAgIHsgbmFtZTogJ1x1NjU3MFx1NjM2RVx1NTIwNlx1Njc5MCcsIGludm9rZUJhc2U6IDE1MDAsIHVzZXJCYXNlOiAxODAsIHN1Y2Nlc3NSYXRlOiA5NC41IH0sXG4gICAgeyBuYW1lOiAnXHU2NTg3XHU2ODQ4XHU1MTk5XHU0RjVDJywgaW52b2tlQmFzZTogMTMyMCwgdXNlckJhc2U6IDE2NSwgc3VjY2Vzc1JhdGU6IDkyLjcgfSxcbiAgICB7IG5hbWU6ICdcdTRFRTNcdTc4MDFcdTVCQTFcdTY3RTUnLCBpbnZva2VCYXNlOiAxMTAwLCB1c2VyQmFzZTogNDEyLCBzdWNjZXNzUmF0ZTogOTYuMSB9LFxuICAgIHsgbmFtZTogJ1x1NjJBNVx1ODg2OFx1NzUxRlx1NjIxMCcsIGludm9rZUJhc2U6IDk4MCwgdXNlckJhc2U6IDg4LCBzdWNjZXNzUmF0ZTogODguOSB9LFxuICAgIHsgbmFtZTogJ1BQVFx1NTIzNlx1NEY1QycsIGludm9rZUJhc2U6IDgyMCwgdXNlckJhc2U6IDk4LCBzdWNjZXNzUmF0ZTogOTAuMiB9LFxuICAgIHsgbmFtZTogJ1x1NEYxQVx1OEJBRVx1N0VBQVx1ODk4MScsIGludm9rZUJhc2U6IDcyMCwgdXNlckJhc2U6IDE0Miwgc3VjY2Vzc1JhdGU6IDg0LjMgfSxcbiAgICB7IG5hbWU6ICdcdTdGRkJcdThCRDEnLCBpbnZva2VCYXNlOiA2MjAsIHVzZXJCYXNlOiAzNDUsIHN1Y2Nlc3NSYXRlOiA4OSB9LFxuICAgIHsgbmFtZTogJ1x1NjQxQ1x1N0QyMicsIGludm9rZUJhc2U6IDUyMCwgdXNlckJhc2U6IDc2LCBzdWNjZXNzUmF0ZTogOTEuNSB9LFxuICAgIHsgbmFtZTogJ1x1NzdFNVx1OEJDNlx1NUU5MycsIGludm9rZUJhc2U6IDQzMCwgdXNlckJhc2U6IDAsIHN1Y2Nlc3NSYXRlOiA4Ny44IH0sXG4gICAgeyBuYW1lOiAnXHU5NUVFXHU3QjU0JywgaW52b2tlQmFzZTogMzQwLCB1c2VyQmFzZTogMzQsIHN1Y2Nlc3NSYXRlOiA4My4yIH0sXG4gICAgeyBuYW1lOiAnXHU2NTg3XHU2ODYzXHU2NDU4XHU4OTgxJywgaW52b2tlQmFzZTogMzAwLCB1c2VyQmFzZTogMjk4LCBzdWNjZXNzUmF0ZTogNzIuMyB9LFxuICAgIHsgbmFtZTogJ1x1NEVFM1x1NzgwMVx1ODg2NVx1NTE2OCcsIGludm9rZUJhc2U6IDI2MCwgdXNlckJhc2U6IDU2LCBzdWNjZXNzUmF0ZTogOTQuNSB9LFxuICBdLFxufVxuXG4vKiogXHU1M0Q2XHU2NTc0ICsgXHU0RTA3XHU1MjA2XHU0RjREXHU2Mjk2XHU1MkE4XHVGRjA4XHU1N0ZBXHU0RThFXHU3OUNEXHU1QjUwXHVGRjA5ICovXG5mdW5jdGlvbiBqaXR0ZXIocmFuZCwgYmFzZSwgc2NvcGUpIHtcbiAgcmV0dXJuIE1hdGgucm91bmQoYmFzZSArIChyYW5kKCkgLSAwLjUpICogc2NvcGUgKiBiYXNlKVxufVxuXG4vKiogXHU3NTFGXHU2MjEwXHU2NjBFXHU3RUM2XHU4ODRDXHVGRjFBXHU2ODM5XHU2MzZFIHNlZWQgXHU2Mjk2XHU1MkE4XHVGRjBDXHU0RTE0XHU2NTJGXHU2MzAxIG5hbWUgXHU2QTIxXHU3Q0NBXHU4RkM3XHU2RUU0ICovXG5mdW5jdGlvbiBtYWtlRGV0YWlsUm93cyh0eXBlLCBxKSB7XG4gIGNvbnN0IHNlZWQgPSBoYXNoUGFyYW1zKHEpXG4gIGNvbnN0IHJhbmQgPSBtdWxiZXJyeTMyKHNlZWQpXG4gIHJldHVybiBQT09MW3R5cGVdXG4gICAgLmZpbHRlcigocm93KSA9PiAhcS5uYW1lIHx8IHJvdy5uYW1lLmluY2x1ZGVzKHEubmFtZSkpXG4gICAgLm1hcCgocm93KSA9PiAoe1xuICAgICAgbmFtZTogcm93Lm5hbWUsXG4gICAgICB0eXBlLFxuICAgICAgaW52b2tlQ291bnQ6IE1hdGgubWF4KDEsIGppdHRlcihyYW5kLCByb3cuaW52b2tlQmFzZSwgMC4xNSkpLFxuICAgICAgdXNlckNvdW50OiByb3cudXNlckJhc2UgPT09IDAgPyBudWxsIDogTWF0aC5tYXgoMSwgaml0dGVyKHJhbmQsIHJvdy51c2VyQmFzZSwgMC4yKSksXG4gICAgICB1c2VSYXRpbzogTWF0aC5taW4oMTAwLCBNYXRoLm1heCg0MCwgKyhqaXR0ZXIocmFuZCwgcm93LnN1Y2Nlc3NSYXRlLCAwLjA1KSAvIDEwKS50b0ZpeGVkKDEpKSksXG4gICAgfSkpXG59XG5cbi8qKiBcdTc1MUZcdTYyMTBcdTMwMENcdTYzMDdcdTY4MDdcdTUzNjFcdTMwMERvdmVydmlldyAqL1xuZnVuY3Rpb24gbWFrZU92ZXJ2aWV3KHR5cGUsIHEpIHtcbiAgY29uc3Qgc2VlZCA9IGhhc2hQYXJhbXMocSlcbiAgY29uc3QgcmFuZCA9IG11bGJlcnJ5MzIoc2VlZClcbiAgY29uc3QgdG90YWwgPSAodHlwZSA9PT0gJ1BMVUdJTicgPyAzMiA6IDIyKSArIE1hdGguZmxvb3IocmFuZCgpICogNSlcbiAgY29uc3QgaW5zdGFsbENvdW50ID0gKHR5cGUgPT09ICdQTFVHSU4nID8gNDI4MCA6IDIxODApICsgTWF0aC5mbG9vcihyYW5kKCkgKiA4MDApXG4gIGNvbnN0IGludm9rZUNvdW50ID0gKHR5cGUgPT09ICdQTFVHSU4nID8gMTI4NDUwMiA6IDk4NDMyMCkgKyBNYXRoLmZsb29yKHJhbmQoKSAqIDUwMDAwKVxuICBjb25zdCB1c2VSYXRpbyA9IHR5cGUgPT09ICdQTFVHSU4nID8gOTIuNCA6IDg4LjdcbiAgcmV0dXJuIHtcbiAgICB0eXBlLFxuICAgIGNvdW50OiB0b3RhbCxcbiAgICBpbnN0YWxsQ291bnQsXG4gICAgaW52b2tlQ291bnQsXG4gICAgdXNlUmF0aW8sXG4gICAgd2Vla1JhdGlvOiArKHJhbmQoKSAqIDEwIC0gMikudG9GaXhlZCgxKSxcbiAgICBpbnN0YWxsV2Vla1JhdGlvOiArKHJhbmQoKSAqIDEyICsgNCkudG9GaXhlZCgxKSxcbiAgICBpbnZva2VXZWVrUmF0aW86ICsocmFuZCgpICogMjAgKyA1KS50b0ZpeGVkKDEpLFxuICAgIHVzZVJhdGlvV2Vla1JhdGlvOiArKHJhbmQoKSAqIDEwIC0gNykudG9GaXhlZCgxKSxcbiAgfVxufVxuXG4vKiogVE9QMTAgKi9cbmZ1bmN0aW9uIG1ha2VUb3AodHlwZSwgcSkge1xuICBjb25zdCByb3dzID0gbWFrZURldGFpbFJvd3ModHlwZSwgcSlcbiAgY29uc3Qgc29ydGVkID0gWy4uLnJvd3NdLnNvcnQoKGEsIGIpID0+IHtcbiAgICBpZiAocS5tZXRyaWMgPT09ICd1c2VyQ291bnQnKSByZXR1cm4gYi51c2VyQ291bnQgLSBhLnVzZXJDb3VudFxuICAgIHJldHVybiBiLmludm9rZUNvdW50IC0gYS5pbnZva2VDb3VudFxuICB9KVxuICByZXR1cm4gc29ydGVkLnNsaWNlKDAsIDEwKS5tYXAoKHIsIGkpID0+ICh7XG4gICAgcmFuazogaSArIDEsXG4gICAgbmFtZTogci5uYW1lLFxuICAgIHR5cGUsXG4gICAgaW52b2tlQ291bnQ6IHIuaW52b2tlQ291bnQsXG4gICAgdXNlckNvdW50OiByLnVzZXJDb3VudCA/PyAwLFxuICB9KSlcbn1cblxuLyoqIFx1NUI4OVx1ODhDNVx1OEQ4Qlx1NTJCRlx1RkYwOFx1NjdGMSArIFx1NjI5OFx1N0VCRlx1RkYwOSAqL1xuZnVuY3Rpb24gbWFrZUluc3RhbGxUcmVuZCh0eXBlLCBxKSB7XG4gIGNvbnN0IHNlZWQgPSBoYXNoUGFyYW1zKHsgdHlwZSwgLi4ucSB9KVxuICBjb25zdCByYW5kID0gbXVsYmVycnkzMihzZWVkKVxuICBjb25zdCBkYXlzID0gcS5yYW5nZURheXMgPT09ICc5MCcgPyA5MCA6IHEucmFuZ2VEYXlzID09PSAnMzAnID8gMzAgOiA3XG4gIGNvbnN0IGl0ZW1zID0gW11cbiAgbGV0IHByZXYgPSAxMFxuICBmb3IgKGxldCBpID0gZGF5cyAtIDE7IGkgPj0gMDsgaS0tKSB7XG4gICAgY29uc3QgZCA9IG5ldyBEYXRlKClcbiAgICBkLnNldERhdGUoZC5nZXREYXRlKCkgLSBpKVxuICAgIGNvbnN0IHZhbHVlID0gTWF0aC5tYXgoNSwgTWF0aC5yb3VuZChwcmV2ICsgKHJhbmQoKSAtIDAuNCkgKiA2KSlcbiAgICBjb25zdCBncm93dGggPSBwcmV2ID09PSAwID8gMCA6ICsoKCh2YWx1ZSAtIHByZXYpIC8gcHJldikgKiAxMDApLnRvRml4ZWQoMSlcbiAgICBpdGVtcy5wdXNoKHtcbiAgICAgIGRhdGU6IGAke2QuZ2V0RnVsbFllYXIoKX0tJHtTdHJpbmcoZC5nZXRNb250aCgpICsgMSkucGFkU3RhcnQoMiwgJzAnKX0tJHtTdHJpbmcoZC5nZXREYXRlKCkpLnBhZFN0YXJ0KDIsICcwJyl9YCxcbiAgICAgIGluc3RhbGxDb3VudDogdmFsdWUsXG4gICAgICBpbnN0YWxsR3Jvd3RoOiBncm93dGgsXG4gICAgfSlcbiAgICBwcmV2ID0gdmFsdWVcbiAgfVxuICByZXR1cm4gaXRlbXNcbn1cblxuLyoqIFx1NEY3Rlx1NzUyOFx1OEQ4Qlx1NTJCRlx1RkYwOFx1NTNDQyBZIFx1OEY3NFx1NjI5OFx1N0VCRlx1RkYwOSAqL1xuZnVuY3Rpb24gbWFrZUludm9rZVRyZW5kKHR5cGUsIHEpIHtcbiAgY29uc3Qgc2VlZCA9IGhhc2hQYXJhbXMoeyB0eXBlLCB0eXBlXzI6ICdpbnZva2UnLCAuLi5xIH0pXG4gIGNvbnN0IHJhbmQgPSBtdWxiZXJyeTMyKHNlZWQpXG4gIGNvbnN0IGRheXMgPSBxLnJhbmdlRGF5cyA9PT0gJzkwJyA/IDkwIDogcS5yYW5nZURheXMgPT09ICczMCcgPyAzMCA6IDdcbiAgY29uc3QgaXRlbXMgPSBbXVxuICBsZXQgaW52UHJldiA9IDgwMFxuICBsZXQgdXNlclByZXYgPSA1MFxuICBmb3IgKGxldCBpID0gZGF5cyAtIDE7IGkgPj0gMDsgaS0tKSB7XG4gICAgY29uc3QgZCA9IG5ldyBEYXRlKClcbiAgICBkLnNldERhdGUoZC5nZXREYXRlKCkgLSBpKVxuICAgIGNvbnN0IGludm9rZSA9IE1hdGgubWF4KDEwMCwgTWF0aC5yb3VuZChpbnZQcmV2ICsgKHJhbmQoKSAtIDAuNSkgKiAzMDApKVxuICAgIGNvbnN0IHVzZXIgPSBNYXRoLm1heCg1LCBNYXRoLnJvdW5kKHVzZXJQcmV2ICsgKHJhbmQoKSAtIDAuNSkgKiAyMCkpXG4gICAgaXRlbXMucHVzaCh7XG4gICAgICBkYXRlOiBgJHtkLmdldEZ1bGxZZWFyKCl9LSR7U3RyaW5nKGQuZ2V0TW9udGgoKSArIDEpLnBhZFN0YXJ0KDIsICcwJyl9LSR7U3RyaW5nKGQuZ2V0RGF0ZSgpKS5wYWRTdGFydCgyLCAnMCcpfWAsXG4gICAgICBpbnZva2VDb3VudDogaW52b2tlLFxuICAgICAgdXNlckNvdW50OiB1c2VyLFxuICAgIH0pXG4gICAgaW52UHJldiA9IGludm9rZVxuICAgIHVzZXJQcmV2ID0gdXNlclxuICB9XG4gIHJldHVybiBpdGVtc1xufVxuXG4vKiogXHU2NzJDXHU1NzMwXHU1Qjg5XHU4OEM1XHU1MjA2XHU1RTAzXHVGRjA4XHU2MzA5XHU1Qjg5XHU4OEM1XHU2NTcwXHU5MUNGXHU1MzNBXHU5NUY0XHVGRjA5ICovXG5mdW5jdGlvbiBtYWtlRGlzdHJpYnV0aW9uRGlzdCgpIHtcbiAgLy8gaW5zdGFsbENvdW50IFx1NjMwOVx1NTMzQVx1OTVGNFx1NEUyRFx1NEY0RFx1NjU3MFx1NEYzMFx1N0I5N1x1RkYwOFx1NkJDRlx1NEUyQVx1NzUyOFx1NjIzN1x1NTcyOFx1OEJFNVx1NTMzQVx1OTVGNFx1NTE4NVx1ODhDNVx1NzY4NFx1OEZEMVx1NEYzQ1x1NjAzQlx1NjU3MFx1RkYwOVx1RkYwQ1x1NEZCRlx1NEU4RVx1NTIwN1x1NjM2MiBzZXJpZXMgXHU1NDBFXHU4MDg5XHU3NzNDXHU3NzBCXHU4OUMxXHU4MDU0XHU1MkE4XG4gIHJldHVybiBbXG4gICAgeyBsYWJlbDogJzAtNSBcdTRFMkEnLCB1c2VyQ291bnQ6IDEyMCwgaW5zdGFsbENvdW50OiAyNDAgfSxcbiAgICB7IGxhYmVsOiAnNi0xMCBcdTRFMkEnLCB1c2VyQ291bnQ6IDg1LCBpbnN0YWxsQ291bnQ6IDY4MCB9LFxuICAgIHsgbGFiZWw6ICcxMS0xNSBcdTRFMkEnLCB1c2VyQ291bnQ6IDUyLCBpbnN0YWxsQ291bnQ6IDY3NiB9LFxuICAgIHsgbGFiZWw6ICcxNi0yMCBcdTRFMkEnLCB1c2VyQ291bnQ6IDI4LCBpbnN0YWxsQ291bnQ6IDUwNCB9LFxuICAgIHsgbGFiZWw6ICcyMS0yNSBcdTRFMkEnLCB1c2VyQ291bnQ6IDEyLCBpbnN0YWxsQ291bnQ6IDI3NiB9LFxuICAgIHsgbGFiZWw6ICcyNlx1NEVFNVx1NEUwQScsIHVzZXJDb3VudDogNiwgaW5zdGFsbENvdW50OiAxOTIgfSxcbiAgXVxufVxuXG4vKiogXHU1Qjg5XHU4OEM1XHU4RDhCXHU1MkJGXHVGRjA4XHU2MzA5XHU2NUU1XHU2NzFGXHVGRjA5XHUyMDE0XHUyMDE0IFx1NTIwNlx1NUUwM1x1NTZGRVwiXHU1Qjg5XHU4OEM1XHU4RDhCXHU1MkJGXCJcdTZBMjFcdTVGMEZcdTRFMTNcdTc1MjhcdUZGMUFcdTZCQ0ZcdTY1RTVcdTY1QjBcdTU4OUVcIlx1NUI4OVx1ODhDNVx1NzUyOFx1NjIzN1x1NjU3MFwiKyBcdTYwM0JcIlx1NUI4OVx1ODhDNVx1NkIyMVx1NjU3MFwiICovXG5mdW5jdGlvbiBtYWtlRGlzdHJpYnV0aW9uVHJlbmQodHlwZSwgcSkge1xuICBjb25zdCBzZWVkID0gaGFzaFBhcmFtcyh7IHR5cGUsIG1vZGU6ICdkaXN0cmlidXRpb25fdHJlbmQnLCAuLi5xIH0pXG4gIGNvbnN0IHJhbmQgPSBtdWxiZXJyeTMyKHNlZWQpXG4gIGNvbnN0IGRheXMgPSBxLnJhbmdlRGF5cyA9PT0gJzkwJyA/IDkwIDogcS5yYW5nZURheXMgPT09ICczMCcgPyAzMCA6IDdcbiAgY29uc3QgaXRlbXMgPSBbXVxuICBsZXQgdXNlclByZXYgPSAodHlwZSA9PT0gJ1BMVUdJTicgPyAyMiA6IDE4KSArIE1hdGguZmxvb3IocmFuZCgpICogNClcbiAgZm9yIChsZXQgaSA9IGRheXMgLSAxOyBpID49IDA7IGktLSkge1xuICAgIGNvbnN0IGQgPSBuZXcgRGF0ZSgpXG4gICAgZC5zZXREYXRlKGQuZ2V0RGF0ZSgpIC0gaSlcbiAgICAvLyBcdTZCQ0ZcdTY1RTVcIlx1NUI4OVx1ODhDNVx1NzUyOFx1NjIzN1x1NjU3MFwiXHU1NzI4IGJhc2UgXHU5NjQ0XHU4RkQxXHU4RjdCXHU1RkFFXHU2Mjk2XHU1MkE4XHVGRjBDXHU2QTIxXHU2MkRGXHU4OEM1XHU2NzNBXHU1ODlFXHU5MUNGXG4gICAgY29uc3QgdXNlckNvdW50ID0gTWF0aC5tYXgoMiwgTWF0aC5yb3VuZCh1c2VyUHJldiArIChyYW5kKCkgLSAwLjQ1KSAqIDUpKVxuICAgIC8vIFx1NkJDRlx1NjVFNVwiXHU1Qjg5XHU4OEM1XHU2QjIxXHU2NTcwXCJcdTYzMDkgdXNlckNvdW50IFx1MDBENyBcdTVFNzNcdTU3NDdcdTZCQ0ZcdTc1MjhcdTYyMzdcdTg4QzVcdTY3M0FcdTY1NzBcdUZGMDhcdTIyNDggXHU1MzNBXHU5NUY0XHU1NzQ3XHU1MDNDXHVGRjA5XHU0RjMwXHU3Qjk3XG4gICAgY29uc3QgYXZnUGVyVXNlciA9IGkgJSA3IDwgMyA/IDEuNCA6IDIuNlxuICAgIGNvbnN0IGluc3RhbGxDb3VudCA9IE1hdGgucm91bmQodXNlckNvdW50ICogYXZnUGVyVXNlcilcbiAgICBpdGVtcy5wdXNoKHtcbiAgICAgIGxhYmVsOiBgJHtTdHJpbmcoZC5nZXRNb250aCgpICsgMSkucGFkU3RhcnQoMiwgJzAnKX0tJHtTdHJpbmcoZC5nZXREYXRlKCkpLnBhZFN0YXJ0KDIsICcwJyl9YCxcbiAgICAgIHVzZXJDb3VudCxcbiAgICAgIGluc3RhbGxDb3VudCxcbiAgICB9KVxuICAgIHVzZXJQcmV2ID0gdXNlckNvdW50XG4gIH1cbiAgcmV0dXJuIGl0ZW1zXG59XG5cbi8qKiBcdTY2MEVcdTdFQzZcdTUyMDZcdTk4NzUgKi9cbmZ1bmN0aW9uIG1ha2VEZXRhaWwodHlwZSwgcSkge1xuICBjb25zdCByb3dzID0gbWFrZURldGFpbFJvd3ModHlwZSwgcSlcbiAgY29uc3Qgc29ydEJ5ID0gcS5zb3J0QnkgfHwgJ2ludm9rZUNvdW50J1xuICBjb25zdCBkaXIgPSAocS5zb3J0RGlyIHx8ICdkZXNjJykgPT09ICdhc2MnID8gMSA6IC0xXG4gIHJvd3Muc29ydCgoYSwgYikgPT4ge1xuICAgIGNvbnN0IGF2ID0gc29ydEJ5ID09PSAndXNlUmF0aW8nID8gYS51c2VSYXRpbyA6IGEuaW52b2tlQ291bnRcbiAgICBjb25zdCBidiA9IHNvcnRCeSA9PT0gJ3VzZVJhdGlvJyA/IGIudXNlUmF0aW8gOiBiLmludm9rZUNvdW50XG4gICAgcmV0dXJuIChhdiAtIGJ2KSAqIGRpclxuICB9KVxuICBjb25zdCBwYWdlID0gTnVtYmVyKHEucGFnZSB8fCAxKVxuICBjb25zdCBzaXplID0gTnVtYmVyKHEuc2l6ZSB8fCAyMClcbiAgY29uc3QgdG90YWwgPSByb3dzLmxlbmd0aFxuICBjb25zdCBsaXN0ID0gcm93cy5zbGljZSgocGFnZSAtIDEpICogc2l6ZSwgKHBhZ2UgLSAxKSAqIHNpemUgKyBzaXplKVxuICByZXR1cm4geyBsaXN0LCB0b3RhbCwgcGFnZSwgc2l6ZSB9XG59XG5cbi8qKiBcdTUzNTVcdTY3NjFcdTY2MEVcdTdFQzYgKyBcdTZCQ0ZcdTY1RTVcdThEOEJcdTUyQkZcdUZGMDhtYXN0ZXItZGV0YWlsIFx1NTNGM1x1NEZBN1x1OEJFNlx1NjBDNVx1OTc2Mlx1Njc3Rlx1RkYwOSAqL1xuZnVuY3Rpb24gbWFrZURldGFpbEJ5TmFtZSh0eXBlLCBxKSB7XG4gIGNvbnN0IGFsbCA9IG1ha2VEZXRhaWxSb3dzKHR5cGUsIHEpXG4gIGNvbnN0IHJvdyA9IGFsbC5maW5kKChyKSA9PiByLm5hbWUgPT09IHEubmFtZSkgfHwgYWxsWzBdXG4gIGlmICghcm93KSByZXR1cm4gbnVsbFxuICBjb25zdCBzZWVkID0gaGFzaFBhcmFtcyh7IHR5cGUsIG5hbWU6IHEubmFtZSwgLi4ucSB9KVxuICBjb25zdCByYW5kID0gbXVsYmVycnkzMihzZWVkKVxuICBjb25zdCBkYXlzID0gcS5yYW5nZURheXMgPT09ICc5MCcgPyA5MCA6IHEucmFuZ2VEYXlzID09PSAnMzAnID8gMzAgOiA3XG4gIGNvbnN0IGRhaWx5ID0gW11cbiAgLy8gXHU1NkY0XHU3RUQ1XHU4QkU1IHJvdyBcdTc2ODQgaW52b2tlL3VzZXIgXHU0RTBBXHU0RTBCXHU2Q0UyXHU1MkE4IH4gMzAlXG4gIGxldCBpbnYgPSByb3cuaW52b2tlQ291bnQgLyBNYXRoLm1heCgxLCBkYXlzKVxuICBsZXQgdXNlciA9IChyb3cudXNlckNvdW50IHx8IDApIC8gTWF0aC5tYXgoMSwgZGF5cylcbiAgZm9yIChsZXQgaSA9IGRheXMgLSAxOyBpID49IDA7IGktLSkge1xuICAgIGNvbnN0IGQgPSBuZXcgRGF0ZSgpXG4gICAgZC5zZXREYXRlKGQuZ2V0RGF0ZSgpIC0gaSlcbiAgICBjb25zdCBpbnZKaXR0ZXIgPSBNYXRoLm1heCgxLCBNYXRoLnJvdW5kKGludiAqICgwLjcgKyByYW5kKCkgKiAwLjYpKSlcbiAgICBjb25zdCB1c2VySml0dGVyID0gTWF0aC5tYXgoMCwgTWF0aC5yb3VuZCh1c2VyICogKDAuNyArIHJhbmQoKSAqIDAuNikpKVxuICAgIGRhaWx5LnB1c2goe1xuICAgICAgZGF0ZTogYCR7ZC5nZXRGdWxsWWVhcigpfS0ke1N0cmluZyhkLmdldE1vbnRoKCkgKyAxKS5wYWRTdGFydCgyLCAnMCcpfS0ke1N0cmluZyhkLmdldERhdGUoKSkucGFkU3RhcnQoMiwgJzAnKX1gLFxuICAgICAgaW52b2tlQ291bnQ6IGludkppdHRlcixcbiAgICAgIHVzZXJDb3VudDogdXNlckppdHRlcixcbiAgICB9KVxuICB9XG4gIC8vIFx1NjcwMFx1OEZEMVx1NkQzQlx1OERDM1x1NjVGNlx1OTVGNFx1RkYxQVx1NkEyMVx1NjJERlx1NEUzQVx1NjcwMFx1OEZEMSAxIFx1NUMwRlx1NjVGNlx1NTE4NVxuICBjb25zdCByZWNlbnQgPSBuZXcgRGF0ZSgpXG4gIHJlY2VudC5zZXRIb3VycyhyZWNlbnQuZ2V0SG91cnMoKSAtIE1hdGguZmxvb3IocmFuZCgpICogNjApKVxuICByZXR1cm4ge1xuICAgIC4uLnJvdyxcbiAgICBkYWlseSxcbiAgICByZWNlbnRBY3RpdmVUaW1lOiByZWNlbnQudG9JU09TdHJpbmcoKSxcbiAgICBkZXNjcmlwdGlvbjogYCR7cm93Lm5hbWV9XHVGRjFBXHU2NzJDJHt0eXBlID09PSAnUExVR0lOJyA/ICdcdTYzRDJcdTRFRjYnIDogJ1x1NjI4MFx1ODBGRCd9XHU3NTI4XHU0RThFXHU2NUU1XHU1RTM4XHU4RkQwXHU4NDI1XHVGRjBDXHU4QzAzXHU3NTI4XHU5MUNGXHU4RjgzXHU5QUQ4XHVGRjBDXHU1RUZBXHU4QkFFXHU2MzAxXHU3RUVEXHU1MTczXHU2Q0U4XHU2MjEwXHU1MjlGXHU3Mzg3XHU2MzA3XHU2ODA3XHUzMDAyYCxcbiAgfVxufVxuXG4vKiogXHU1MTY4XHU5MEU4XHU4REVGXHU3NTMxXHU1MUZEXHU2NTcwXHU2NjIwXHU1QzA0ICovXG5leHBvcnQgY29uc3QgY2FwYWJpbGl0eU1vY2sgPSB7XG4gICcvdjEvY2FwYWJpbGl0eS9vdmVydmlldyc6IChxKSA9PiAoe1xuICAgIGNvZGU6IDAsXG4gICAgbWVzc2FnZTogJ09LJyxcbiAgICBkYXRhOiBtYWtlT3ZlcnZpZXcocS50eXBlIHx8ICdQTFVHSU4nLCBxKSxcbiAgfSksXG4gICcvdjEvY2FwYWJpbGl0eS90b3AnOiAocSkgPT4gKHtcbiAgICBjb2RlOiAwLFxuICAgIG1lc3NhZ2U6ICdPSycsXG4gICAgZGF0YTogeyBtZXRyaWM6IHEubWV0cmljIHx8ICdpbnZva2VDb3VudCcsIGl0ZW1zOiBtYWtlVG9wKHEudHlwZSB8fCAnUExVR0lOJywgcSkgfSxcbiAgfSksXG4gICcvdjEvY2FwYWJpbGl0eS90cmVuZC9pbnN0YWxsJzogKHEpID0+ICh7XG4gICAgY29kZTogMCxcbiAgICBtZXNzYWdlOiAnT0snLFxuICAgIGRhdGE6IHsgbWV0cmljOiBxLm1ldHJpYyB8fCAnaW5zdGFsbEdyb3d0aCcsIGl0ZW1zOiBtYWtlSW5zdGFsbFRyZW5kKHEudHlwZSB8fCAnUExVR0lOJywgcSkgfSxcbiAgfSksXG4gICcvdjEvY2FwYWJpbGl0eS90cmVuZC9pbnZva2UnOiAocSkgPT4gKHtcbiAgICBjb2RlOiAwLFxuICAgIG1lc3NhZ2U6ICdPSycsXG4gICAgZGF0YTogeyBpdGVtczogbWFrZUludm9rZVRyZW5kKHEudHlwZSB8fCAnUExVR0lOJywgcSkgfSxcbiAgfSksXG4gICcvdjEvY2FwYWJpbGl0eS9kaXN0cmlidXRpb24nOiAocSkgPT4ge1xuICAgIGNvbnN0IG1ldHJpYyA9IHEubWV0cmljIHx8ICdJTlNUQUxMX0RJU1QnXG4gICAgcmV0dXJuIHtcbiAgICAgIGNvZGU6IDAsXG4gICAgICBtZXNzYWdlOiAnT0snLFxuICAgICAgZGF0YToge1xuICAgICAgICBtZXRyaWMsXG4gICAgICAgIGJ1Y2tldHM6XG4gICAgICAgICAgbWV0cmljID09PSAnSU5TVEFMTF9ESVNUJ1xuICAgICAgICAgICAgPyBtYWtlRGlzdHJpYnV0aW9uRGlzdCgpXG4gICAgICAgICAgICA6IG1ha2VEaXN0cmlidXRpb25UcmVuZChxLnR5cGUgfHwgJ1BMVUdJTicsIHEpLFxuICAgICAgfSxcbiAgICB9XG4gIH0sXG4gICcvdjEvY2FwYWJpbGl0eS9kZXRhaWwnOiAocSkgPT4ge1xuICAgIGNvbnN0IHIgPSBtYWtlRGV0YWlsKHEudHlwZSB8fCAnUExVR0lOJywgcSlcbiAgICByZXR1cm4geyBjb2RlOiAwLCBtZXNzYWdlOiAnT0snLCBkYXRhOiByIH1cbiAgfSxcbiAgJy92MS9jYXBhYmlsaXR5L2RldGFpbC9ieS1uYW1lJzogKHEpID0+IHtcbiAgICBjb25zdCByID0gbWFrZURldGFpbEJ5TmFtZShxLnR5cGUgfHwgJ1BMVUdJTicsIHEpXG4gICAgaWYgKCFyKSByZXR1cm4geyBjb2RlOiAxMDAxLCBtZXNzYWdlOiAnXHU2NzJBXHU2MjdFXHU1MjMwJywgZGF0YTogbnVsbCB9XG4gICAgcmV0dXJuIHsgY29kZTogMCwgbWVzc2FnZTogJ09LJywgZGF0YTogciB9XG4gIH0sXG4gICcvdjEvY2FwYWJpbGl0eS90ZW5hbnRzJzogKCkgPT4gKHtcbiAgICBjb2RlOiAwLFxuICAgIG1lc3NhZ2U6ICdPSycsXG4gICAgZGF0YToge1xuICAgICAgbGlzdDogW1xuICAgICAgICB7IGlkOiAnJywgbmFtZTogJ1x1NTE2OFx1OTBFOFx1NzlERlx1NjIzNycgfSxcbiAgICAgICAgeyBpZDogJ3RfMDAxJywgbmFtZTogJ1x1NzkzQVx1NEY4Qlx1NzlERlx1NjIzN0EnIH0sXG4gICAgICAgIHsgaWQ6ICd0XzAwMicsIG5hbWU6ICdcdTc5M0FcdTRGOEJcdTc5REZcdTYyMzdCJyB9LFxuICAgICAgXSxcbiAgICB9LFxuICB9KSxcbn1cblxuZXhwb3J0IGNvbnN0IENBUEFCSUxJVFlfTU9DS19QQVRIUyA9IE9iamVjdC5rZXlzKGNhcGFiaWxpdHlNb2NrKVxuIl0sCiAgIm1hcHBpbmdzIjogIjtBQUFpWSxTQUFTLG9CQUFvQjtBQUM5WixPQUFPLFNBQVM7QUFDaEIsU0FBUyxlQUFlLE9BQUFBLFlBQVc7QUFDbkMsT0FBTyxnQkFBZ0I7QUFDdkIsT0FBTyxnQkFBZ0I7QUFDdkIsU0FBUywyQkFBMkI7OztBQ09wQyxTQUFTLFdBQVcsR0FBRztBQUNyQixRQUFNLE1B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LEtBQUs7QUFFMUIsVUFBTSxJQUFJLENBQUM7QUFDWCxVQUFNLElBQUksSUFBSUMsS0FBSSxJQUFJLEtBQUssa0JBQWtCO0FBQzdDLE1BQUUsYUFBYSxRQUFRLENBQUMsR0FBRyxNQUFNO0FBQy9CLFFBQUUsQ0FBQyxJQUFJO0FBQUEsSUFDVCxDQUFDO0FBRUQsVUFBTSxPQUFPLGVBQWUsT0FBTyxFQUFFLENBQUM7QUFDdEMsVUFBTSxPQUFPLEtBQUssVUFBVSxJQUFJO0FBR2hDLFlBQVEsSUFBSSxxQkFBcUIsT0FBTyxNQUFNLEtBQUssVUFBVSxDQUFDLENBQUMsRUFBRTtBQUNqRSxRQUFJLGFBQWE7QUFDakIsUUFBSSxVQUFVLGdCQUFnQixpQ0FBaUM7QUFDL0QsUUFBSSxVQUFVLCtCQUErQixHQUFHO0FBQ2hELFFBQUksSUFBSSxJQUFJO0FBQUEsRUFDZDtBQUNGO0FBR0EsSUFBTyxzQkFBUSxhQUFhO0FBQUEsRUFDMUIsU0FBUztBQUFBLElBQ1AsSUFBSTtBQUFBO0FBQUEsSUFFSixXQUFXO0FBQUEsTUFDVCxXQUFXLENBQUMsb0JBQW9CLENBQUM7QUFBQSxJQUNuQyxDQUFDO0FBQUEsSUFDRCxXQUFXO0FBQUEsTUFDVCxXQUFXLENBQUMsb0JBQW9CLENBQUM7QUFBQSxJQUNuQyxDQUFDO0FBQUEsSUFDRDtBQUFBO0FBQUEsTUFFRSxNQUFNO0FBQUEsTUFDTixnQkFBZ0IsUUFBUTtBQUN0QixlQUFPLFlBQVksSUFBSSx5QkFBeUIsQ0FBQztBQUFBLE1BQ25EO0FBQUEsSUFDRjtBQUFBLEVBQ0Y7QUFBQSxFQUNBLFNBQVM7QUFBQSxJQUNQLE9BQU87QUFBQSxNQUNMLEtBQUssY0FBYyxJQUFJQSxLQUFJLFNBQVMsd0NBQWUsQ0FBQztBQUFBLElBQ3REO0FBQUEsRUFDRjtBQUFBLEVBQ0EsUUFBUTtBQUFBLElBQ04sTUFBTTtBQUFBLElBQ04sT0FBTztBQUFBO0FBQUEsTUFFTCxRQUFRO0FBQUEsUUFDTixRQUFRO0FBQUEsUUFDUixjQUFjO0FBQUEsTUFDaEI7QUFBQSxJQUNGO0FBQUEsRUFDRjtBQUFBLEVBQ0EsT0FBTztBQUFBO0FBQUEsSUFFTCxlQUFlO0FBQUEsTUFDYixRQUFRO0FBQUEsUUFDTixjQUFjO0FBQUEsVUFDWixjQUFjLENBQUMsT0FBTyxjQUFjLFNBQVMsT0FBTztBQUFBLFVBQ3BELGdCQUFnQixDQUFDLGNBQWM7QUFBQSxVQUMvQixTQUFTLENBQUMsU0FBUztBQUFBLFFBQ3JCO0FBQUEsTUFDRjtBQUFBLElBQ0Y7QUFBQSxFQUNGO0FBQ0YsQ0FBQzsiLAogICJuYW1lcyI6IFsiVVJMIiwgIlVSTCJdCn0K
