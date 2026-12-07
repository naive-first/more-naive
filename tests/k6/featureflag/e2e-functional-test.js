import http from 'k6/http';
import { check, fail, sleep } from 'k6';

/**
 * Feature Flag 블랙박스 기능 E2E 검증 스크립트 (k6 일원화).
 *
 * 클라이언트는 플래그 키를 모르고 고정 엔드포인트(GET /api/feature-flag/demo)만 호출하며,
 * 서버 내부에서 지정된 플래그 키(기본값: demo-v2-rollout)를 조회해 v1/v2로 라우팅합니다.
 *
 * 검증 항목:
 *   1) 플래그 생성/설정 / 목록 조회 / 상세 조회 / 비율 수정
 *   2) 0% (OFF) -> 항상 v1, 100% (ON) -> 항상 v2
 *   3) 50% 비율 분배 확인 (v1/v2 모두 합리적 범위로 분배)
 *   4) (선택) VERIFY_STICKY=true 지정 시 X-User-Id Sticky 일관성 및 단조성 검증
 *   5) (선택) SECONDARY_BASE_URL 지정 시 다중 인스턴스 Redis Pub/Sub 2초 이내 즉시 전파
 *
 * 실행 예시:
 *   k6 run -e BASE_URL=http://localhost:8080 tests/k6/featureflag/e2e-functional-test.js
 *   k6 run -e BASE_URL=http://localhost:8080 -e SECONDARY_BASE_URL=http://localhost:8081 tests/k6/featureflag/e2e-functional-test.js
 */

const BASE_URL = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
const SECONDARY_BASE_URL = (__ENV.SECONDARY_BASE_URL || '').replace(/\/$/, '');
const FLAG_KEY = __ENV.FLAG_KEY || 'demo-v2-rollout';
const VERIFY_STICKY = (__ENV.VERIFY_STICKY || 'false').toLowerCase() === 'true';

export const options = {
  vus: 1,
  iterations: 1,
  thresholds: {
    checks: ['rate==1.0'],
  },
};

function ensureFlag(flagKey, rolloutPercentage) {
  const existing = http.get(`${BASE_URL}/api/feature-flag/flags/${flagKey}`);
  if (existing.status === 200) {
    return updateRollout(flagKey, rolloutPercentage);
  }
  return http.post(
    `${BASE_URL}/api/feature-flag/flags`,
    JSON.stringify({
      flagKey,
      description: 'demo v1/v2 routing flag',
      rolloutPercentage,
      autoRollbackEnabled: true,
      errorRateThreshold: 0.2,
      minSampleSize: 20,
      windowSeconds: 10,
    }),
    { headers: { 'Content-Type': 'application/json' } },
  );
}

function updateRollout(flagKey, rolloutPercentage) {
  return http.put(
    `${BASE_URL}/api/feature-flag/flags/${flagKey}`,
    JSON.stringify({ rolloutPercentage }),
    { headers: { 'Content-Type': 'application/json' } },
  );
}

function callDemo(baseUrl, userId) {
  const headers = userId ? { 'X-User-Id': userId } : {};
  return http.get(`${baseUrl}/api/feature-flag/demo`, { headers });
}

export function setup() {
  const res = ensureFlag(FLAG_KEY, 0);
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

export default function (data) {
  const flagKey = data.flagKey;

  // 1) 목록 & 상세 조회
  const listRes = http.get(`${BASE_URL}/api/feature-flag/flags`);
  check(listRes, {
    '1) list returns 200 and includes flag': (r) =>
      r.status === 200 && Array.isArray(r.json()) && r.json().some((f) => f.flagKey === flagKey),
  });

  const detailRes = http.get(`${BASE_URL}/api/feature-flag/flags/${flagKey}`);
  check(detailRes, {
    '1) detail returns 200 with rolloutPercentage=0': (r) =>
      r.status === 200 && r.json('rolloutPercentage') === 0 && r.json('status') === 'ACTIVE',
  });

  // 2) 0% -> 항상 v1
  let allV1 = true;
  for (let i = 0; i < 30; i++) {
    const r = callDemo(BASE_URL, `off-user-${i}`);
    if (r.status !== 200 || r.json('version') !== 'v1') {
      allV1 = false;
      break;
    }
  }
  check(allV1, { '2) 0% always routes to v1': (ok) => ok === true });

  // 3) 100% -> 항상 v2
  const to100 = updateRollout(flagKey, 100);
  check(to100, { '3) update rollout to 100% succeeds': (r) => r.status === 200 });

  let allV2 = true;
  for (let i = 0; i < 30; i++) {
    const r = callDemo(BASE_URL, `on-user-${i}`);
    if (r.status !== 200 || r.json('version') !== 'v2') {
      allV2 = false;
      break;
    }
  }
  check(allV2, { '3) 100% always routes to v2': (ok) => ok === true });

  // 4) 50% 비율 분배 통계 확인 (200회 호출)
  check(updateRollout(flagKey, 50), { '4) update rollout to 50% succeeds': (r) => r.status === 200 });
  let v2Count = 0;
  for (let i = 0; i < 200; i++) {
    const r = callDemo(BASE_URL, `ratio-user-${i}`);
    if (r.status === 200 && r.json('version') === 'v2') v2Count++;
  }
  check(v2Count, {
    '4) 50% rollout distributes within reasonable range (60..140 of 200)': (c) => c >= 60 && c <= 140,
  });

  // 5) 선택: Sticky 일관성 및 단조성 (VERIFY_STICKY=true일 때만 실행)
  if (VERIFY_STICKY) {
    check(updateRollout(flagKey, 30), { '5) update rollout to 30% succeeds': (r) => r.status === 200 });
    const v2UsersAt30 = [];
    let stickyConsistent = true;
    for (let i = 0; i < 100; i++) {
      const userId = `sticky-user-${i}`;
      const first = callDemo(BASE_URL, userId).json('version');
      const second = callDemo(BASE_URL, userId).json('version');
      if (first !== second) {
        stickyConsistent = false;
        break;
      }
      if (first === 'v2') v2UsersAt30.push(userId);
    }
    check(stickyConsistent && v2UsersAt30.length > 0 && v2UsersAt30.length < 100, {
      '5) X-User-Id sticky hashing is consistent at 30%': (ok) => ok === true,
    });

    check(updateRollout(flagKey, 70), { '5) update rollout to 70% succeeds': (r) => r.status === 200 });
    let monotonic = true;
    for (const userId of v2UsersAt30) {
      if (callDemo(BASE_URL, userId).json('version') !== 'v2') {
        monotonic = false;
        break;
      }
    }
    check(monotonic, {
      '5) increasing rollout 30% -> 70% preserves existing v2 users (monotonicity)': (ok) => ok === true,
    });
  }

  // 6) 선택: 다중 인스턴스 Redis Pub/Sub 즉시 전파 검증
  if (SECONDARY_BASE_URL) {
    check(updateRollout(flagKey, 0), { '6) reset rollout to 0% on primary': (r) => r.status === 200 });
    sleep(0.5);
    const warm = callDemo(SECONDARY_BASE_URL, 'pubsub-user');
    check(warm, {
      '6) secondary warmed up with v1': (r) => r.status === 200 && r.json('version') === 'v1',
    });

    check(updateRollout(flagKey, 100), { '6) update rollout to 100% on primary': (r) => r.status === 200 });
    let propagated = false;
    for (let attempt = 0; attempt < 20; attempt++) {
      const r = callDemo(SECONDARY_BASE_URL, 'pubsub-user');
      if (r.status === 200 && r.json('version') === 'v2') {
        propagated = true;
        break;
      }
      sleep(0.1);
    }
    check(propagated, {
      '6) secondary reflects change via Redis Pub/Sub within 2s': (ok) => ok === true,
    });
  }
}

export function teardown(data) {
  updateRollout(data.flagKey, 0);
}
