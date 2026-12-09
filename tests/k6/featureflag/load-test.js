import http from 'k6/http';
import { check, fail } from 'k6';
import { Trend, Counter } from 'k6/metrics';

/**
 * Feature Flag Read/Write SLO 부하 테스트.
 *
 * 목표 SLO (docs/feature-flag/design.md):
 *   - Read(GET /api/feature-flag/demo) API p95 < 50ms
 *   - Write(PUT /api/feature-flag/flags/{flagKey}) API p95 < 200ms
 *   - 기준 목표 처리량: 2,500 RPS (로컬 스모크 기본값은 200 RPS)
 *
 * 실행 예시:
 *   k6 run -e BASE_URL=http://localhost:8080 tests/k6/featureflag/load-test.js
 *   k6 run -e BASE_URL=http://localhost:8080 -e TARGET_RPS=2500 -e DURATION=60s tests/k6/featureflag/load-test.js
 */

const BASE_URL = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
const TARGET_RPS = Number(__ENV.TARGET_RPS || 200);
const WRITE_RPS = Number(__ENV.WRITE_RPS || 5);
const DURATION = __ENV.DURATION || '30s';
const FLAG_KEY = __ENV.FLAG_KEY || 'demo-v2-rollout';

const readLatency = new Trend('read_latency', true);
const writeLatency = new Trend('write_latency', true);
const v1Responses = new Counter('demo_v1_responses');
const v2Responses = new Counter('demo_v2_responses');

export const options = {
  scenarios: {
    demo_reads: {
      executor: 'constant-arrival-rate',
      exec: 'readDemo',
      rate: TARGET_RPS,
      timeUnit: '1s',
      duration: DURATION,
      preAllocatedVUs: Math.min(Math.max(Math.ceil(TARGET_RPS / 10), 20), 500),
      maxVUs: Math.min(Math.max(Math.ceil(TARGET_RPS / 2), 100), 2000),
    },
    admin_writes: {
      executor: 'constant-arrival-rate',
      exec: 'writeFlag',
      rate: WRITE_RPS,
      timeUnit: '1s',
      duration: DURATION,
      preAllocatedVUs: 5,
      maxVUs: 20,
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    read_latency: ['p(95)<50'],
    write_latency: ['p(95)<200'],
  },
};

export function setup() {
  const payload = JSON.stringify({
    flagKey: FLAG_KEY,
    description: 'k6 load test flag',
    rolloutPercentage: 50,
    autoRollbackEnabled: true,
    errorRateThreshold: 0.2,
    minSampleSize: 20,
    windowSeconds: 10,
  });

  const existing = http.get(`${BASE_URL}/api/feature-flag/flags/${FLAG_KEY}`);
  const res =
    existing.status === 200
      ? http.put(`${BASE_URL}/api/feature-flag/flags/${FLAG_KEY}`, payload, {
          headers: { 'Content-Type': 'application/json' },
        })
      : http.post(`${BASE_URL}/api/feature-flag/flags`, payload, {
          headers: { 'Content-Type': 'application/json' },
        });
  if (res.status !== 201 && res.status !== 200) {
    fail(`setup failed: ensure flag returned ${res.status} (${res.body})`);
  }
  http.put(
    `${BASE_URL}/api/feature-flag/demo/fault`,
    JSON.stringify({ failureRate: 0.0, latencyMs: 0 }),
    { headers: { 'Content-Type': 'application/json' } },
  );
  return { flagKey: FLAG_KEY };
}

export function readDemo() {
  const res = http.get(`${BASE_URL}/api/feature-flag/demo`, {
    tags: { endpoint: 'demo_read' },
  });
  readLatency.add(res.timings.duration);

  check(res, {
    'demo status is 200': (r) => r.status === 200,
    'demo version is v1 or v2': (r) => {
      if (r.status !== 200) return false;
      const version = r.json('version');
      if (version === 'v1') v1Responses.add(1);
      if (version === 'v2') v2Responses.add(1);
      return version === 'v1' || version === 'v2';
    },
  });
}

export function writeFlag(data) {
  const percentages = [25, 50, 75];
  const next = percentages[Math.floor(Math.random() * percentages.length)];
  const res = http.put(
    `${BASE_URL}/api/feature-flag/flags/${data.flagKey}`,
    JSON.stringify({ rolloutPercentage: next }),
    {
      headers: { 'Content-Type': 'application/json' },
      tags: { endpoint: 'flag_write' },
    },
  );
  writeLatency.add(res.timings.duration);

  check(res, {
    'write status is 200': (r) => r.status === 200,
  });
}

export function teardown(data) {
  http.put(
    `${BASE_URL}/api/feature-flag/flags/${data.flagKey}`,
    JSON.stringify({ rolloutPercentage: 0 }),
    { headers: { 'Content-Type': 'application/json' } },
  );
}
