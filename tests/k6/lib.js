import http from 'k6/http';
import { sleep } from 'k6';

export const BASE_URL = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
export const SECONDARY_BASE_URL = (__ENV.SECONDARY_BASE_URL || BASE_URL).replace(/\/$/, '');
export const FLAG_KEY = 'demo-v2-rollout';

const JSON_HEADERS = { headers: { 'Content-Type': 'application/json' } };

export function putFlag(rolloutPercentage, baseUrl = BASE_URL, params = {}) {
  return http.put(`${baseUrl}/api/feature-flags/${FLAG_KEY}`, JSON.stringify({ rolloutPercentage }), { ...JSON_HEADERS, ...params });
}

export function getFlag(baseUrl = BASE_URL) {
  return http.get(`${baseUrl}/api/feature-flags/${FLAG_KEY}`, { responseCallback: http.expectedStatuses(200, 404) });
}

export function deleteFlag(baseUrl = BASE_URL) {
  return http.del(`${baseUrl}/api/feature-flags/${FLAG_KEY}`);
}

export function getMetrics(baseUrl = BASE_URL) {
  return http.get(`${baseUrl}/api/feature-flags/${FLAG_KEY}/metrics`);
}

export function putFault(failureRate, latencyMs = 0, baseUrl = BASE_URL) {
  return http.put(`${baseUrl}/api/demo/fault`, JSON.stringify({ failureRate, latencyMs }), JSON_HEADERS);
}

export function callDemo(baseUrl = BASE_URL, params = {}) {
  return http.get(`${baseUrl}/api/demo`, { responseCallback: http.expectedStatuses(200, 503), ...params });
}

export function demoVersion(response) {
  try {
    return response.json('version');
  } catch (error) {
    return null;
  }
}

export function rolloutPercentage(baseUrl = BASE_URL) {
  const response = getFlag(baseUrl);
  return response.status === 200 ? response.json('rolloutPercentage') : null;
}

export function countVersions(baseUrl, requestCount) {
  const counts = { v1: 0, v2: 0, failed: 0 };
  const responses = http.batch(Array.from({ length: requestCount }, () => ['GET', `${baseUrl}/api/demo`, null, { responseCallback: http.expectedStatuses(200, 503) }]));
  for (const response of responses) {
    if (response.status === 503) {
      counts.failed += 1;
    } else if (demoVersion(response) === 'v2') {
      counts.v2 += 1;
    } else if (demoVersion(response) === 'v1') {
      counts.v1 += 1;
    }
  }
  return counts;
}

export function waitUntil(condition, timeoutMs, intervalMs = 50) {
  const startedAt = Date.now();
  while (Date.now() - startedAt < timeoutMs) {
    if (condition()) {
      return Date.now() - startedAt;
    }
    sleepMs(intervalMs);
  }
  return null;
}

export function sleepMs(milliseconds) {
  sleep(milliseconds / 1000);
}
