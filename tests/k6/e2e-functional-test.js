import { check, fail, group } from 'k6';
import http from 'k6/http';
import { Trend } from 'k6/metrics';
import {
  BASE_URL, SECONDARY_BASE_URL, FLAG_KEY,
  callDemo, countVersions, deleteFlag, demoVersion, getFlag, getMetrics, putFault, putFlag, waitUntil,
} from './lib.js';

const propagationMs = new Trend('flag_propagation_ms', true);

export const options = {
  vus: 1,
  iterations: 1,
  thresholds: {
    checks: ['rate==1'],
    flag_propagation_ms: ['max<2000'],
  },
};

export function setup() {
  putFault(0, 0);
  deleteFlag();
}

export default function () {
  group('플래그가 없으면 전부 v1', () => {
    check(getFlag(), { '단건 조회 404': (response) => response.status === 404 });
    const counts = countVersions(BASE_URL, 50);
    check(counts, { '50건 모두 v1': (value) => value.v1 === 50 });
  });

  group('관리 API', () => {
    const created = putFlag(0);
    check(created, {
      '생성 200': (response) => response.status === 200,
      '생성 version 0': (response) => response.json('version') === 0,
    });
    const updated = putFlag(30);
    check(updated, {
      '수정 200': (response) => response.status === 200,
      '수정 비율 30': (response) => response.json('rolloutPercentage') === 30,
      '수정 version 1': (response) => response.json('version') === 1,
    });
    const list = http.get(`${BASE_URL}/api/feature-flags`);
    check(list, { '목록에 플래그 포함': (response) => response.json().some((flag) => flag.flagKey === FLAG_KEY) });
    const unknown = http.get(`${BASE_URL}/api/feature-flags/unknown-flag`, { responseCallback: http.expectedStatuses(404) });
    check(unknown, { 'enum에 없는 키 404': (response) => response.status === 404 });
    const metrics = getMetrics();
    check(metrics, {
      '메트릭 200': (response) => response.status === 200,
      '메트릭 윈도우 10초': (response) => response.json('windowSeconds') === 10,
    });
  });

  group('비율 분배', () => {
    putFlag(0);
    check(countVersions(BASE_URL, 100), { '0%: 100건 모두 v1': (value) => value.v1 === 100 });
    putFlag(100);
    check(countVersions(BASE_URL, 100), { '100%: 100건 모두 v2': (value) => value.v2 === 100 });
    putFlag(50);
    const counts = countVersions(BASE_URL, 400);
    check(counts, { '50%: v2 비율 40~60%': (value) => value.v2 >= 160 && value.v2 <= 240 });
  });

  group('다른 서버로 전파', () => {
    putFlag(0);
    waitUntil(() => demoVersion(callDemo(SECONDARY_BASE_URL)) === 'v1', 2000);
    putFlag(100);
    const toV2 = waitUntil(() => demoVersion(callDemo(SECONDARY_BASE_URL)) === 'v2', 5000, 20);
    check(toV2, { '0% → 100% 2초 안에 전파': (elapsed) => elapsed !== null && elapsed < 2000 });
    propagationMs.add(toV2 === null ? 5000 : toV2);
    putFlag(0);
    const toV1 = waitUntil(() => countVersions(SECONDARY_BASE_URL, 10).v1 === 10, 5000, 20);
    check(toV1, { '100% → 0% 2초 안에 전파': (elapsed) => elapsed !== null && elapsed < 2000 });
    propagationMs.add(toV1 === null ? 5000 : toV1);
  });

  group('삭제', () => {
    check(deleteFlag(), { '삭제 204': (response) => response.status === 204 });
    check(getFlag(), { '삭제 후 404': (response) => response.status === 404 });
  });
}

export function teardown() {
  deleteFlag();
}
