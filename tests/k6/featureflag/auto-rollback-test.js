import http from 'k6/http';
import { check, fail, sleep } from 'k6';
import { Counter } from 'k6/metrics';

/**
 * Feature Flag 장애 주입 → 503 응답 관측 → 중앙 자동 롤백(0%, v1 복귀) → 수동 재활성화 시나리오 테스트.
 *
 * 클라이언트는 고정 엔드포인트(GET /api/feature-flag/demo)를 호출하고,
 * 서버 내부에서 지정된 플래그 키(기본값: demo-v2-rollout)를 조회해 라우팅합니다.
 *
 * 실행 예시:
 *   k6 run -e BASE_URL=http://localhost:8080 tests/k6/featureflag/auto-rollback-test.js
 */

const BASE_URL = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
const FLAG_KEY = __ENV.FLAG_KEY || 'demo-v2-rollout';

const v2Errors = new Counter('observed_v2_503_errors');
const v1AfterRollback = new Counter('observed_v1_after_rollback');

export const options = {
  vus: 1,
  iterations: 1,
  thresholds: {
    observed_v2_503_errors: ['count>=20'],
    observed_v1_after_rollback: ['count>=20'],
    checks: ['rate==1.0'],
  },
};

export function setup() {
  const payload = JSON.stringify({
    flagKey: FLAG_KEY,
    description: 'k6 auto rollback scenario',
    rolloutPercentage: 100,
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
    fail(`setup failed: status=${res.status}, body=${res.body}`);
  }
  http.put(
    `${BASE_URL}/api/feature-flag/demo/fault`,
    JSON.stringify({ failureRate: 0.0, latencyMs: 0 }),
    { headers: { 'Content-Type': 'application/json' } },
  );
  return { flagKey: FLAG_KEY };
}

export default function (data) {
  const flagKey = data.flagKey;

  // 1) 정상 상태: 100% v2 확인
  const healthyRes = http.get(`${BASE_URL}/api/feature-flag/demo`);
  check(healthyRes, {
    '1) initial state returns 200 v2': (r) => r.status === 200 && r.json('version') === 'v2',
  });

  // 2) v2 장애 100% 주입
  const faultRes = http.put(
    `${BASE_URL}/api/feature-flag/demo/fault`,
    JSON.stringify({ failureRate: 1.0, latencyMs: 0 }),
    { headers: { 'Content-Type': 'application/json' } },
  );
  check(faultRes, {
    '2) fault injection accepted': (r) => r.status === 200,
  });

  // 3) 트래픽 발생: 요청 단위 폴백 없이 503 응답을 그대로 수신해야 함
  for (let i = 0; i < 25; i++) {
    const res = http.get(`${BASE_URL}/api/feature-flag/demo`);
    if (res.status === 503 && res.json('version') === 'v2') {
      v2Errors.add(1);
    }
  }

  // 4) 중앙 워커가 자동 롤백(0%, AUTO_ROLLBACK)을 완료할 때까지 최대 8초 대기
  let rolledBack = false;
  for (let attempt = 0; attempt < 25; attempt++) {
    const detail = http.get(`${BASE_URL}/api/feature-flag/flags/${flagKey}`);
    if (
      detail.status === 200 &&
      detail.json('rolloutPercentage') === 0 &&
      detail.json('status') === 'AUTO_ROLLBACK'
    ) {
      rolledBack = true;
      break;
    }
    sleep(0.3);
  }
  check(rolledBack, {
    '4) flag auto-rolled back to 0% (AUTO_ROLLBACK)': (ok) => ok === true,
  });

  // 5) 롤백 완료 후 모든 요청이 v1(200 OK)으로 복귀하는지 확인
  let allV1 = true;
  for (let i = 0; i < 20; i++) {
    const res = http.get(`${BASE_URL}/api/feature-flag/demo`);
    if (res.status === 200 && res.json('version') === 'v1') {
      v1AfterRollback.add(1);
    } else {
      allV1 = false;
    }
  }
  check(allV1, {
    '5) all post-rollback traffic routed to v1 (200 OK)': (ok) => ok === true,
  });

  // 6) 장애 해제 후 수동 재활성화(100%) 시 과거 에러 버킷으로 즉시 재롤백되지 않는지 확인
  const clearFault = http.put(
    `${BASE_URL}/api/feature-flag/demo/fault`,
    JSON.stringify({ failureRate: 0.0, latencyMs: 0 }),
    { headers: { 'Content-Type': 'application/json' } },
  );
  check(clearFault, { '6) fault cleared': (r) => r.status === 200 });

  const reactivate = http.put(
    `${BASE_URL}/api/feature-flag/flags/${flagKey}`,
    JSON.stringify({ rolloutPercentage: 100 }),
    { headers: { 'Content-Type': 'application/json' } },
  );
  check(reactivate, {
    '6) manual reactivation returns ACTIVE': (r) => r.status === 200 && r.json('status') === 'ACTIVE',
  });

  sleep(2.5);
  const afterWait = http.get(`${BASE_URL}/api/feature-flag/flags/${flagKey}`);
  const v2Recovered = http.get(`${BASE_URL}/api/feature-flag/demo`);
  check(afterWait, {
    '6) flag stays ACTIVE at 100% after reactivation': (r) =>
      r.status === 200 && r.json('rolloutPercentage') === 100 && r.json('status') === 'ACTIVE',
  });
  check(v2Recovered, {
    '6) traffic routes to v2 again after reactivation': (r) =>
      r.status === 200 && r.json('version') === 'v2',
  });
}

export function teardown(data) {
  http.put(
    `${BASE_URL}/api/feature-flag/demo/fault`,
    JSON.stringify({ failureRate: 0.0, latencyMs: 0 }),
    { headers: { 'Content-Type': 'application/json' } },
  );
  http.put(
    `${BASE_URL}/api/feature-flag/flags/${data.flagKey}`,
    JSON.stringify({ rolloutPercentage: 0 }),
    { headers: { 'Content-Type': 'application/json' } },
  );
}
