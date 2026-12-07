import { check, group } from 'k6';
import { Counter, Trend } from 'k6/metrics';
import {
  BASE_URL, SECONDARY_BASE_URL,
  countVersions, deleteFlag, getMetrics, putFault, putFlag, rolloutPercentage, sleepMs,
} from './lib.js';

const FAILURE_RATE = Number(__ENV.FAILURE_RATE || 0.5);
const ROLLOUT_PERCENTAGE = Number(__ENV.ROLLOUT_PERCENTAGE || 30);
const rollbackMs = new Trend('auto_rollback_ms', true);
const injectedFailures = new Counter('injected_failures');

export const options = {
  vus: 1,
  iterations: 1,
  thresholds: {
    checks: ['rate==1'],
    auto_rollback_ms: ['max<5000'],
  },
};

export function setup() {
  putFault(0, 0);
  deleteFlag();
}

function sendTraffic() {
  const primary = countVersions(BASE_URL, 20);
  const secondary = countVersions(SECONDARY_BASE_URL, 20);
  return { v1: primary.v1 + secondary.v1, v2: primary.v2 + secondary.v2, failed: primary.failed + secondary.failed };
}

export default function () {
  group('장애 주입 → 503 → 자동 롤백', () => {
    putFlag(ROLLOUT_PERCENTAGE);
    sleepMs(1100);
    putFault(FAILURE_RATE, 0);
    const injectedAt = Date.now();
    let failedCount = 0;
    let rolledBackAfter = null;
    while (Date.now() - injectedAt < 15000) {
      failedCount += sendTraffic().failed;
      if (rolloutPercentage() === 0) {
        rolledBackAfter = Date.now() - injectedAt;
        break;
      }
    }
    injectedFailures.add(failedCount);
    rollbackMs.add(rolledBackAfter === null ? 15000 : rolledBackAfter);
    check(failedCount, { '폴백 없이 503 응답': (value) => value > 0 });
    check(rolledBackAfter, { '5초 안에 0%로 자동 롤백': (elapsed) => elapsed !== null && elapsed < 5000 });
  });

  group('롤백 후 전부 v1', () => {
    sleepMs(500);
    check(countVersions(BASE_URL, 50), { '주 서버 50건 모두 v1': (value) => value.v1 === 50 });
    check(countVersions(SECONDARY_BASE_URL, 50), { '다른 서버 50건 모두 v1': (value) => value.v1 === 50 });
  });

  group('장애 해제 후 다시 켜도 재롤백 없음', () => {
    putFault(0, 0);
    sleepMs(1500);
    putFlag(ROLLOUT_PERCENTAGE);
    const startedAt = Date.now();
    let failedCount = 0;
    while (Date.now() - startedAt < 6000) {
      failedCount += sendTraffic().failed;
    }
    check(failedCount, { '재활성화 후 503 없음': (value) => value === 0 });
    check(rolloutPercentage(), { '6초 뒤에도 비율 유지': (value) => value === ROLLOUT_PERCENTAGE });
    check(getMetrics(), { '새 윈도우 에러율 0': (response) => response.json('errorRate') === 0 });
  });
}

export function teardown() {
  putFault(0, 0);
  deleteFlag();
}
