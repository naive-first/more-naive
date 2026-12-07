# Feature Flag 2주 차 작업 계획 및 역할 분배

> 기준 설계서: [design.md](design.md)  
> 기준 브랜치: `feature-flag-base`  
> 구현 참여자: **@kimbank**, **@myeongha** (PM: `@rookedsysc`)

---

## 1. 작업 방식 및 검증 전략

1. `feature-flag-base` 브랜치를 이번 주차 공통 베이스로 사용합니다.
   - 설계 문서([design.md](design.md)), 작업 계획(이 문서), **k6 기능 E2E · 자동 롤백 · 부하 테스트 스크립트**가 포함되어 있습니다.
2. 킥오프에서 **Track A**와 **Track B** 담당자를 확정하고, 각자 `feature-flag-base`에서 피처 브랜치를 분기해 병렬 구현합니다.
   - 예: `feat/feature-flag-core` (Track A), `feat/feature-flag-auto-rollback` (Track B)
3. **테스트 전략 (리뷰 반영)**:
   - **백엔드 (`backend/src/test`)**: 비율 분배 해싱/단조성, `version` 역전 방지, 에러율 임계치 및 `metrics_reset_at` 판정 등 **핵심 로직 단위 테스트**에 집중합니다. *(Testcontainers 기반 Redis/PG 통합 테스트는 구현 여유 시 선택 검토)*
   - **블랙박스 E2E / 자동 롤백 / 부하 테스트 (`tests/k6/`)**: **k6로 일원화**하여 로컬 및 배포된 Proxmox k8s 환경 모두 같은 스크립트로 검증합니다.

---

## 2. 공통 패키지 및 모듈 경계

기존 코드(`com.naivefirst.morenaive`)와 충돌하지 않도록 신규 패키지를 분리합니다.

```text
backend/src/main/kotlin/com/naivefirst/morenaive/featureflag/
├── config/               # FeatureFlagProperties, FeatureFlagConfig
├── domain/               # 순수 도메인 모델·정책 (Entity, Snapshot, FlagStatus, TrafficRouter, AutoRollbackEvaluator, FaultConfig, WindowMetrics, Exceptions)
├── dto/                  # Request / Response DTO
├── application/          # 유스케이스 및 포트 (port/*, AdminService, EvaluationService, AutoRollbackWorker)
└── infrastructure/
    ├── in/               # 인바운드 어댑터 (Controller + *ControllerDocs, ApiErrors, PubSubSubscriber)
    └── out/              # 아웃바운드 어댑터 (Repository, Caffeine L1, Redis L2/PubSub, Metrics/Lock/Fault)
```

### 트랙 간 연동 인터페이스 (3개 계약)

Track A와 Track B가 병렬 작업하더라도 아래 3개 인터페이스만 고정하면 독립 구현이 가능합니다.

1. **`FeatureFlagMetricsRecorder`** (Track B 구현 → Track A `DemoController`에서 호출)
   - `recordV2Success(flagKey: String)`
   - `recordV2Failure(flagKey: String)`
2. **`FaultInjectionService`** (Track B 구현 → Track A `DemoController`에서 `v2` 실행 시 호출)
   - `getFaultConfig(flagKey: String): FaultConfig`
   - `updateFaultConfig(flagKey: String, config: FaultConfig): FaultConfig`
   - `deleteFaultConfig(flagKey: String)`
   - `applyFaultIfConfigured(flagKey: String)` (지연 적용 및 `failureRate` 확률로 `SimulatedV2FailureException` 발생)
3. **`FeatureFlagRollbackExecutor`** (Track A 구현 → Track B `AutoRollbackWorker`가 장애 판정 시 호출)
   - `executeAutoRollback(flagKey: String, expectedVersion: Long, reason: String): Boolean`
   - 관리자가 비율을 `0%`로 바꾸는 파이프라인을 재사용해 `DB 0%·AUTO_ROLLBACK CAS 업데이트 → Redis L2 갱신 → Redis Pub/Sub 발행`을 수행합니다.

---

## 3. 2인 역할 분배 (Track A / Track B)

### Track A — Core Flag 관리, Cache-Aside & Pub/Sub, 비율 분배 엔진
- **담당자**: **`@myeongha`**
- **핵심 책임**: 최소 관리 API, L1/L2 캐시 및 Pub/Sub 즉시 동기화, `0~100%` 비율 라우팅, 자동 롤백 실행 파이프라인 제공

| # | 작업 항목 | 산출물 / 세부 내용 |
| --- | --- | --- |
| A-1 | 로컬 Redis 환경 & Gradle 의존성 추가 | `backend/compose.yaml`에 `redis:7-alpine` 추가, `build.gradle.kts`에 `spring-boot-starter-data-redis` + `caffeine` 추가, `application.yaml` 설정 |
| A-2 | Flyway 마이그레이션 & 엔티티/레포지토리 | `V2__create_feature_flags.sql` (`feature_flags`), `FeatureFlagEntity`, Repository |
| A-3 | 플래그 최소 관리 API + Swagger 문서 | `POST/GET/PUT/DELETE /api/feature-flags` (목록·생성·비율 `0~100%` 변경 중심, 과도한 CRUD 경계값 검증 제외) |
| A-4 | L1(Caffeine) + L2(Redis) Cache-Aside 구현 | `ff:config:{flagKey}` TTL 60s + jitter, L1 TTL 30s, Redis 장애 시 DB fallback |
| A-5 | Redis Pub/Sub 즉시 전파 구현 | `ff:events:config-changed` 발행/구독, `version` 비교로 구버전 덮어쓰기 방지 |
| A-6 | 비율 분배 엔진 + 고정 Demo API (`v1`/`v2`) | 비율 분배(Naive Random / Sticky 협의 확정), 고정 엔드포인트 `GET /api/demo` (서버 내부에서 고정 플래그 키 `demo-v2-rollout` 조회 → `v1`/`v2` 라우팅, `v2` 장애 시 폴백 없이 `503` 반환) |
| A-7 | `executeAutoRollback(...)` 제공 + 단위 테스트 | DB CAS + L2 갱신 + Pub/Sub 발행 + 비율 분배·`version` 역전 방지 단위 테스트 |

**Track A 완료 기준**:
- [ ] 비율 분배 및 L1 `version` 동기화 단위 테스트 통과
- [ ] `k6 run tests/k6/e2e-functional-test.js` (단일 & 다중 인스턴스 Pub/Sub 전파 포함) 통과

---

### Track B — 장애 식별, 중앙 자동 롤백, Fault Injection & k6 검증
- **담당자**: **`@kimbank`**
- **핵심 책임**: Redis 중앙 메트릭 집계, 자동 롤백(감시·중복 방지·전환 연동), 장애 주입 제어, k6 성능/장애 검증

| # | 작업 항목 | 산출물 / 세부 내용 |
| --- | --- | --- |
| B-1 | Redis 시간 버킷 메트릭 기록기 | `ff:metrics:{flagKey}:sec:{epochSec}` Hash(`success`, `failure`) 증가 + TTL 부여, Fail-open 예외 처리 |
| B-2 | 슬라이딩 윈도우 집계기 + 조회 API | 최근 `windowSeconds` 및 `metrics_reset_at` 이후 버킷 합산, `GET /api/feature-flags/{flagKey}/metrics` |
| B-3 | 장애 감시 스케줄러 + 단위 테스트 | 1초 주기로 활성 플래그의 최근 10초 `v2` 에러율을 확인해 임계치(샘플 20건 이상 & 에러율 20% 이상) 초과 여부를 판정 |
| B-4 | 다중 서버 중복 롤백 방지 & 자동 전환 연동 | 서버(Pod)가 여러 대일 때 동시에 롤백되지 않도록 Redis 락으로 1대만 실행하고, Track A의 `executeAutoRollback`을 호출해 DB `0%(v1)` 전환 + Redis 캐시·Pub/Sub 전파 |
| B-5 | 장애 주입(Fault Injection) API & 구현 | `GET/PUT /api/demo/fault`, Redis 저장으로 다중 인스턴스 공유 |
| B-6 | k6 자동 롤백 & 부하 검증 리포트 | 로컬 및 배포된 k8s 환경에서 `e2e-functional-test.js`, `auto-rollback-test.js`, `load-test.js` (`Read p95 ≤ 50ms / Write p95 ≤ 200ms / 2,500 TPS`) 실행 및 병목 분석 |

**Track B 완료 기준**:
- [ ] 슬라이딩 윈도우 에러율·`metrics_reset_at`·임계치 판정 단위 테스트 통과
- [ ] `k6 run tests/k6/auto-rollback-test.js` 및 `k6 run tests/k6/load-test.js` 통과 및 결과 정리

---

## 4. 권장 일정 (1주 구현 사이클)

| 시점 | 목표 |
| --- | --- |
| **Day 0 (킥오프)** | 설계서 리뷰(15분) → Track A / Track B 담당자 배정 → 공통 인터페이스 3개 확정 → 각자 피처 브랜치 생성 |
| **Day 1 ~ 2** | **Track A**: Redis 세팅, Flyway, 최소 관리 API, L1/L2 캐시<br>**Track B**: 메트릭 버킷 기록/집계기, Fault Injection API |
| **Day 3 ~ 4** | **Track A**: Redis Pub/Sub, 비율 분배 엔진, Demo API, 단위 테스트<br>**Track B**: 자동 롤백 워커 + 분산 락, 메트릭 조회 API, 단위 테스트 |
| **Day 5** | 두 트랙 `feature-flag-base` 통합 → k6 기능 E2E + 자동 롤백 전 시나리오 통과 |
| **Day 6** | k6 부하 테스트(`2,500 TPS` / Read `50ms` / Write `200ms`) 실행 및 병목 튜닝 |
| **Day 7 (스터디 리뷰)** | 구현 결과 데모, 트레이드오프 및 부하 테스트 결과 회고 공유 |

---

## 5. 검증 실행 방법

### 5.1 백엔드 단위/기존 통합 테스트 (CI 기본 실행)
```bash
MORE_NAIVE_ENV=dev direnv exec config/env backend/gradlew -p backend test
```

### 5.2 k6 기능 E2E · 자동 롤백 · 부하 테스트
자세한 옵션은 [tests/k6/README.md](../../tests/k6/README.md)를 참고하세요.
```bash
# 1) 기능 E2E (단일 / 다중 인스턴스 Pub/Sub 전파 포함)
k6 run -e BASE_URL=http://localhost:8080 tests/k6/e2e-functional-test.js
k6 run -e BASE_URL=http://localhost:8080 -e SECONDARY_BASE_URL=http://localhost:8081 tests/k6/e2e-functional-test.js

# 2) 장애 주입 → 503 → 중앙 자동 롤백 → 수동 재활성화 검증
k6 run -e BASE_URL=http://localhost:8080 tests/k6/auto-rollback-test.js

# 3) Read/Write SLO 및 TPS 부하 테스트 (기본 200 RPS → 목표 2,500 RPS)
k6 run -e BASE_URL=http://localhost:8080 -e TARGET_RPS=2500 tests/k6/load-test.js
```

---

## 6. 킥오프 결정 체크리스트

- [x] **Track A / Track B 담당자** 배정 (`Track A: @myeongha`, `Track B: @kimbank`)
- [x] **비율 분배 방식** 확정 (요청 단위 Naive Random, Sticky 해싱 제외)
- [ ] **prod/VM k8s 연계 여부** 확인 (`origin/feat/redis-cluter` 머지 일정, 백엔드 `replicaCount` 2~3대 설정, Argo CD 추적 브랜치)
- [ ] **장애 판정 임계치 기본값** 최종 확인 (`windowSeconds=10`, `minSampleSize=20`, `errorRateThreshold=0.20`)
