// k6 压测脚本：ibmirestapi 核心读接口。
// 文档见同目录 README.md；k6 文档：https://k6.io/docs/
//
// 环境变量：
//   BASE_URL        API 地址，默认 http://localhost:8080
//   CLIENT_ID       OAuth client id，默认 ibmiops
//   CLIENT_SECRET   OAuth client secret，默认 change-me-iops（仅本地开发）
//   ADMIN_TOKEN     可选；带 ibmi.admin 权限的 Bearer token，设置后才会跑 admin 审计场景
//
// 运行：k6 run scripts/loadtest/api-load.js

import http from 'k6/http';
import { check, group, sleep } from 'k6';

const BASE_URL = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/+$/, '');
const CLIENT_ID = __ENV.CLIENT_ID || 'ibmiops';
const CLIENT_SECRET = __ENV.CLIENT_SECRET || 'change-me-iops';
const ADMIN_TOKEN = __ENV.ADMIN_TOKEN || '';

const scenarios = {
  // 分阶段 ramp-up：先小流量预热，再升到目标并发，最后平滑降到 0。
  browse: {
    executor: 'ramping-vus',
    startVUs: 0,
    stages: [
      { duration: '30s', target: 5 },
      { duration: '1m', target: 10 },
      { duration: '2m', target: 10 },
      { duration: '30s', target: 0 },
    ],
    gracefulRampDown: '10s',
  },
};

// admin 审计接口需要 admin 身份，只有提供 ADMIN_TOKEN 时才加入该场景。
if (ADMIN_TOKEN) {
  scenarios.adminAudit = {
    executor: 'constant-vus',
    vus: 1,
    duration: '1m',
    startTime: '30s',
    exec: 'adminAudit',
  };
}

export const options = {
  scenarios,
  thresholds: {
    // p95 < 1000ms，HTTP 错误率 < 5%。
    http_req_duration: ['p(95)<1000'],
    http_req_failed: ['rate<0.05'],
  },
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'max'],
};

export function setup() {
  const res = http.post(
    `${BASE_URL}/api/v1/auth/token`,
    {
      grant_type: 'client_credentials',
      client_id: CLIENT_ID,
      client_secret: CLIENT_SECRET,
    },
    { tags: { name: 'POST /api/v1/auth/token' } },
  );

  check(res, { 'token acquired (HTTP 200)': (r) => r.status === 200 });
  if (res.status !== 200) {
    throw new Error(`Failed to obtain token: HTTP ${res.status} ${res.body}`);
  }

  const body = res.json();
  if (!body || !body.access_token) {
    throw new Error('Token response has no access_token');
  }

  return { token: body.access_token, adminToken: ADMIN_TOKEN };
}

function authHeaders(token) {
  return { Authorization: `Bearer ${token}`, Accept: 'application/json' };
}

function get(url, token, name) {
  const res = http.get(url, { headers: authHeaders(token), tags: { name } });
  check(res, { [`${name}: HTTP 200`]: (r) => r.status === 200 });
  return res;
}

export default function (data) {
  group('servers', () => {
    get(`${BASE_URL}/api/v1/servers`, data.token, 'GET /api/v1/servers');
  });

  group('orders', () => {
    get(
      `${BASE_URL}/api/v1/servers/US400CND/orders?size=20`,
      data.token,
      'GET /api/v1/servers/US400CND/orders?size=20',
    );
  });

  sleep(1);
}

export function adminAudit(data) {
  if (!data.adminToken) {
    return;
  }

  group('admin audit', () => {
    get(`${BASE_URL}/api/v1/admin/audit?size=20`, data.adminToken, 'GET /api/v1/admin/audit?size=20');
  });

  sleep(1);
}
