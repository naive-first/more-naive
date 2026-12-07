import { check } from 'k6';
import http from 'k6/http';
import { BASE_URL, SECONDARY_BASE_URL, deleteFlag, putFault, putFlag } from './lib.js';

const TARGET_RPS = Number(__ENV.TARGET_RPS || 2500);
const WRITE_RPS = Number(__ENV.WRITE_RPS || 5);
const DURATION = __ENV.DURATION || '30s';
const ROLLOUT_PERCENTAGE = Number(__ENV.ROLLOUT_PERCENTAGE || 50);
const BASE_URLS = [BASE_URL, SECONDARY_BASE_URL];

export const options = {
  scenarios: {
    read: {
      executor: 'constant-arrival-rate',
      exec: 'read',
      rate: TARGET_RPS,
      timeUnit: '1s',
      duration: DURATION,
      preAllocatedVUs: Number(__ENV.PRE_ALLOCATED_VUS || 400),
      maxVUs: Number(__ENV.MAX_VUS || 1000),
    },
    write: {
      executor: 'constant-arrival-rate',
      exec: 'write',
      rate: WRITE_RPS,
      timeUnit: '1s',
      duration: DURATION,
      preAllocatedVUs: 1,
      maxVUs: 1,
    },
  },
  thresholds: {
    'http_req_duration{scenario:read}': ['p(95)<50'],
    'http_req_duration{scenario:write}': ['p(95)<200'],
    'http_req_failed{scenario:read}': ['rate<0.01'],
    'http_req_failed{scenario:write}': ['rate<0.01'],
    'dropped_iterations{scenario:read}': ['count<' + Math.ceil(TARGET_RPS * 0.01)],
  },
};

export function setup() {
  putFault(0, 0);
  putFlag(ROLLOUT_PERCENTAGE);
}

export function read() {
  const response = http.get(`${BASE_URLS[__ITER % BASE_URLS.length]}/api/demo`);
  check(response, { 'read 200': (value) => value.status === 200 });
}

export function write() {
  const response = putFlag(ROLLOUT_PERCENTAGE, BASE_URLS[__ITER % BASE_URLS.length]);
  check(response, { 'write 200': (value) => value.status === 200 });
}

export function teardown() {
  deleteFlag();
}
