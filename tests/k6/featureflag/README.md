# Feature Flag k6 검증 스크립트

Feature Flag 기능 E2E, 자동 롤백, 성능 SLO를 **k6로 일원화**해 검증합니다. (로컬 환경 및 배포된 Proxmox k8s 환경 모두 `BASE_URL`만 바꿔 그대로 실행할 수 있습니다.)

## 사전 준비

macOS 기준 k6 설치:
```bash
brew install k6
```

## 1. 기능 E2E 검증 (`e2e-functional-test.js`)

고정 엔드포인트(`GET /api/feature-flag/demo`) 기준으로 플래그 목록/상세/비율 변경, `0%(v1)`·`100%(v2)`·`50%` 비율 분배를 검증합니다. (Sticky 모드 검증이 필요할 때는 `-e VERIFY_STICKY=true` 옵션을 추가합니다.)

```bash
# 단일 인스턴스
k6 run -e BASE_URL=http://localhost:8080 tests/k6/featureflag/e2e-functional-test.js

# 다중 인스턴스(포트 8080, 8081 또는 k8s port-forward 2대) Pub/Sub 즉시 전파 포함
k6 run -e BASE_URL=http://localhost:8080 -e SECONDARY_BASE_URL=http://localhost:8081 tests/k6/featureflag/e2e-functional-test.js
```

## 2. 자동 롤백 시나리오 검증 (`auto-rollback-test.js`)

`PUT /api/feature-flag/demo/fault`로 `v2` 100% 장애 주입 → 요청 단위 폴백 없이 `503` 응답 확인 → 중앙 집계 임계치 초과 후 `0% (AUTO_ROLLBACK)` 자동 전환 → `v1 (200 OK)` 복귀 → 장애 해제 후 수동 재활성화 안정성까지 순서대로 검증합니다.

```bash
k6 run -e BASE_URL=http://localhost:8080 tests/k6/featureflag/auto-rollback-test.js
```

## 3. Read/Write SLO 및 TPS 부하 테스트 (`load-test.js`)

- `read_latency` (`GET /api/feature-flag/demo`): **p95 < 50ms**
- `write_latency` (`PUT /api/feature-flag/flags/{flagKey}`): **p95 < 200ms**
- `http_req_failed`: **< 1%**

```bash
# 로컬 스모크 (기본 200 RPS, 30초)
k6 run -e BASE_URL=http://localhost:8080 tests/k6/featureflag/load-test.js

# 목표 기준 부하 (2,500 RPS, 60초)
k6 run -e BASE_URL=http://localhost:8080 -e TARGET_RPS=2500 -e DURATION=60s tests/k6/featureflag/load-test.js

# 배포된 k8s tailnet 대상 실행 예시
k6 run -e BASE_URL=https://<VM-호스트>/backend -e TARGET_RPS=500 tests/k6/featureflag/load-test.js
```
