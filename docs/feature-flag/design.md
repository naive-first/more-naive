# Feature Flag 시스템 설계서

> 백엔드 시스템 디자인 스터디 1주 차 설계 정리 및 2주 차 구현 기준 문서입니다.  
> 작업 기준 브랜치: `feature-flag-base`

---

## 1. 배경 및 목표

서비스의 기존 구현(`v1`)을 신규 구현(`v2`)으로 안전하게 점진 전환하기 위한 **Feature Flag 및 자동 롤백 시스템**을 설계하고 구현합니다.

### 1.1 핵심 기능 요구사항

1. **피쳐플래그 목록 조회 및 기본 제어**
   - 플래그 생성, 목록/상세 조회, 비율(`0~100%`) 및 롤백 정책 수정
   - *(1주 구현 범위 집중을 위해 별도 이력 테이블/API 및 과도한 CRUD 경계값 검증은 제외합니다.)*
2. **비율 기반 트래픽 전환 (`0 ~ 100%`)**
   - 단순 `ON/OFF`는 비율로 통합합니다 (`0% = OFF (전체 v1)`, `100% = ON (전체 v2)`).
   - `1 ~ 99%` 구간에서는 요청 단위로 `v1` 또는 `v2`로 분기합니다.
3. **장애 식별 (중앙 집계)**
   - `v2` 경로에서 장애가 발생하더라도 **요청 단위로 `v1`에 즉시 폴백하지 않고, 사용자에게는 에러 응답(`503`)을 그대로 반환**합니다.
   - 발생한 성공/실패 결과를 중앙(Redis)에 집계하여 슬라이딩 윈도우 기준 에러율을 계산합니다.
4. **전환 시스템 (수동 제어 + 자동 롤백)**
   - **수동 제어**: 관리자가 비율을 변경하면 다중 서버 환경에서도 모든 인스턴스에 즉시 반영됩니다.
   - **자동 전환**: 중앙 집계 에러율이 임계치를 초과하면 시스템이 자동으로 비율을 `0%`(`v1`)으로 전환하고, 전 서버에 즉시 전파합니다.

### 1.2 비기능 요구사항 (SLO / 트래픽 목표)

1주 차 화이트보드 산정 기준을 바탕으로 아래 목표를 검증 대상으로 삼습니다.

| 항목 | 목표치 | 비고 |
| --- | --- | --- |
| Read API 응답시간 (`GET /api/demo`) | **p95 ≤ 50ms** | L1 로컬 캐시 + L2 Redis Cache-Aside |
| Write API 응답시간 (플래그 변경 / 제어) | **p95 ≤ 200ms** | PostgreSQL 쓰기 + Redis 갱신 + Pub/Sub 발행 |
| 기준 처리량 (Throughput) | **2,500 TPS** | 확장/피크 시나리오 목표: 6,000 TPS (3 × 2,000) |
| 변경 전파 지연 (Propagation Delay) | **≤ 1초** | Redis Pub/Sub 즉시 반영 (유실 시 L1 TTL 안전망) |
| 자동 롤백 감지 및 전환 시간 | **≤ 5초** | 1초 주기 워커 + 10초 슬라이딩 윈도우 기준 |

---

## 2. 전체 아키텍처

### 2.1 컴포넌트 구성

```mermaid
flowchart LR
    Client["Client / k6"]
    Admin["Admin / Operator"]

    subgraph AppCluster["Backend Instances (Spring Boot, N대)"]
        App1["App #1 (L1 Local Cache)"]
        App2["App #2 (L1 Local Cache)"]
        Worker["Auto-Rollback Worker"]
    end

    subgraph DataLayer["Data & Messaging Layer"]
        Redis[("Redis\n- L2 Cache (Cache-Aside)\n- Pub/Sub Channel\n- Metrics Buckets\n- Rollback Lock")]
        PG[("PostgreSQL 17\n- feature_flags")]
    end

    Client -->|"GET /api/demo"| App1
    Client -->|"GET /api/demo"| App2
    Admin -->|"목록 / 비율 변경"| App1

    App1 <-->|"Cache-Aside / Metrics"| Redis
    App2 <-->|"Cache-Aside / Metrics"| Redis
    Redis -.->|"Pub/Sub 즉시 전파"| App1
    Redis -.->|"Pub/Sub 즉시 전파"| App2

    App1 -->|"Source of Truth"| PG
    Worker -->|"윈도우 에러율 집계 & Lock"| Redis
    Worker -->|"자동 0% 전환"| PG
    Worker -->|"Cache 갱신 + Pub/Sub"| Redis
```

### 2.2 읽기 경로 — Cache-Aside (L1 → L2 → DB)

- **L1 (Local Cache, Caffeine)**: 프로세스 메모리에서 플래그 설정을 조회합니다 (`TTL 30초`, 최대 엔트리 제한). 대부분의 읽기 트래픽(2,500+ TPS)을 네트워크 I/O 없이 sub-ms로 처리합니다.
- **L2 (Redis)**: L1 miss 시 Redis(`ff:config:{flagKey}`)를 조회합니다 (`TTL 60초 + jitter`).
- **Source of Truth (PostgreSQL)**: L2 miss 시 DB에서 조회해 L2와 L1에 순차 적재합니다.

### 2.3 쓰기 및 즉시 전파 경로 — DB → Redis → Pub/Sub

```mermaid
sequenceDiagram
    participant Admin as Admin / Auto-Rollback
    participant App1 as App Instance #1
    participant PG as PostgreSQL
    participant Redis as Redis (Cache + Pub/Sub)
    participant App2 as App Instance #2

    Admin->>App1: PUT /api/feature-flags/{flagKey} (ratio=50)
    App1->>PG: UPDATE feature_flags SET ratio=50, version=version+1
    PG-->>App1: Updated Row (version=2)
    App1->>Redis: SET ff:config:{flagKey} (payload, TTL 60s)
    App1->>Redis: PUBLISH ff:events:config-changed {flagKey, version:2}
    App1-->>Admin: 200 OK

    par 모든 인스턴스 L1 즉시 동기화
        Redis-->>App1: Message {flagKey, version:2}
        App1->>App1: L1 갱신/무효화 (version 비교)
    and
        Redis-->>App2: Message {flagKey, version:2}
        App2->>App2: L1 갱신/무효화 (version 비교)
    end
```

- **버전 역전 방지 (`version`)**: 모든 플래그는 단조 증가하는 `version`(BIGINT)을 가집니다. Cache-Aside 적재와 Pub/Sub이 동시에 경합하거나 연속 변경 메시지가 역전 도착할 때, `현재 L1 version >= 들어온 version`이면 구버전 덮어쓰기를 무시합니다.
- **Pub/Sub 유실 대비**: Redis Pub/Sub은 Fire-and-Forget이므로 순간 단절 시 유실될 수 있습니다. L1의 짧은 `TTL(30초)`을 안전망으로 두어 최종 일관성을 보장합니다.

### 2.4 장애 식별 및 중앙 자동 롤백 경로

```mermaid
sequenceDiagram
    participant Client as Client
    participant App as App Instance
    participant Redis as Redis (Metrics & Pub/Sub)
    participant Worker as Auto-Rollback Worker
    participant PG as PostgreSQL

    Client->>App: GET /api/demo
    App->>App: 내부 플래그(demo-v2-rollout) 평가 → v2 선택
    App->>App: v2 로직 실행 → 장애 발생 (요청 폴백 X)
    App->>Redis: HINCRBY ff:metrics:{flagKey}:sec:{ts} failure 1
    App-->>Client: 503 Service Unavailable (에러 그대로 반환)

    loop 1초 주기 점검
        Worker->>Redis: 최근 windowSeconds 버킷 success/failure 합산
        alt total >= minSampleSize AND errorRate >= threshold
            Worker->>Redis: SET ff:lock:rollback:{flagKey} NX PX 3000
            Worker->>PG: UPDATE ratio=0, status=AUTO_ROLLBACK (CAS version)
            Worker->>Redis: SET ff:config:{flagKey} + PUBLISH config-changed
        end
    end

    Client->>App: GET /api/demo (이후 요청)
    App->>App: L1 반영됨 (ratio=0) → v1 선택
    App-->>Client: 200 OK (version="v1")
```

---

## 3. 핵심 알고리즘 및 정책

### 3.1 비율 분배 (`0 ~ 100%`)

| `rolloutPercentage` | 동작 |
| --- | --- |
| `0` | 항상 `v1` (OFF) |
| `100` | 항상 `v2` (ON) |
| `1 ~ 99` | 아래 방안 1 / 방안 2 중 PM 협의 후 최종 확정 |

- **방안 1 (Naive Random — 1주 차 논의 기준)**:
  - 요청마다 `ThreadLocalRandom.current().nextInt(100) < rolloutPercentage`이면 `v2`, 아니면 `v1`을 반환합니다.
  - 구현이 단순하고 트래픽 비율 분산·캐시/PubSub·자동 롤백 본질에 집중할 수 있습니다.
- **방안 2 (Sticky 해싱 포함)**:
  - `X-User-Id` 헤더(또는 `userId` 쿼리) 존재 시 `"$flagKey:$userId"` 결정적 해시(`bucket = hash % 100`)로 같은 유저에게 일관된 버전을 반환하며, 비율 상향 시 단조성을 유지합니다. (미제공 시 Random 또는 `v1` 고정)

### 3.2 장애 식별 및 자동 롤백 조건

- **집계 대상**: `v2` 경로 실행 결과(`success`, `failure`)만 집계합니다. (`v1` 결과는 신규 장애 판단에 섞지 않음)
- **시간 버킷**: Redis에 1초 단위 Hash 버킷(`ff:metrics:{flagKey}:sec:{epochSecond}`)으로 저장하며, 키마다 `EXPIRE (windowSeconds + 30)`을 부여합니다.
  - Redis Cluster 호환을 위해 `{flagKey}` 해시태그를 사용하여 동일 플래그의 버킷이 같은 해시 슬롯에 배치되도록 합니다.
- **자동 롤백 발동 조건** (모두 충족 시):
  1. `autoRollbackEnabled == true` AND `rolloutPercentage > 0`
  2. 최근 `windowSeconds`(기본 `10초`) 내 집계된 `v2` 총 요청 수 `total >= minSampleSize`(기본 `20건`)
  3. 에러율 `failure / total >= errorRateThreshold`(기본 `0.20`, 즉 20%)
- **수동 재활성화 시 엣지 케이스 방지**:
  - 자동 롤백 직후(10초 이내) 관리자가 `rolloutPercentage`를 다시 `> 0`으로 올렸을 때, 롤백 이전의 구 에러 버킷 때문에 즉시 다시 롤백되는 현상을 막기 위해 `metrics_reset_at` 이후의 버킷만 집계합니다.
- **중복 롤백 방지 (다중 인스턴스)**:
  - Redis 분산 락(`SET ff:lock:rollback:{flagKey} {instanceId} NX PX 3000`)과 PostgreSQL 낙관적 락(`WHERE flag_key = ? AND version = ? AND rollout_percentage > 0`)을 이중 안전장치로 적용합니다.

---

## 4. 데이터 모델 및 Redis 키 스키마

### 4.1 PostgreSQL 스키마 (Flyway `V2__create_feature_flags.sql` 초안)

```sql
CREATE TABLE feature_flags (
    flag_key              VARCHAR(100) PRIMARY KEY,
    description           TEXT         NOT NULL DEFAULT '',
    rollout_percentage    INTEGER      NOT NULL CHECK (rollout_percentage BETWEEN 0 AND 100),
    status                VARCHAR(32)  NOT NULL DEFAULT 'ACTIVE', -- ACTIVE | AUTO_ROLLBACK
    auto_rollback_enabled BOOLEAN      NOT NULL DEFAULT TRUE,
    error_rate_threshold  DOUBLE PRECISION NOT NULL DEFAULT 0.20 CHECK (error_rate_threshold > 0.0 AND error_rate_threshold <= 1.0),
    min_sample_size       INTEGER      NOT NULL DEFAULT 20 CHECK (min_sample_size >= 1),
    window_seconds        INTEGER      NOT NULL DEFAULT 10 CHECK (window_seconds BETWEEN 5 AND 300),
    last_rollback_reason  TEXT,
    last_rollback_at      TIMESTAMPTZ,
    metrics_reset_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    version               BIGINT       NOT NULL DEFAULT 1,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
```

### 4.2 Redis 키 및 채널 규약

| 용도 | 키 / 채널 패턴 | 타입 | TTL | 비고 |
| --- | --- | --- | --- | --- |
| L2 플래그 설정 캐시 | `ff:config:{flagKey}` | String (JSON) | 60s + jitter(0~10s) | `version` 포함 |
| 변경 즉시 전파 채널 | `ff:events:config-changed` | Pub/Sub | - | `{"flagKey","version","action"}` |
| v2 1초 단위 메트릭 버킷 | `ff:metrics:{flagKey}:sec:{epochSec}` | Hash (`success`, `failure`) | `windowSeconds + 30s` | `{flagKey}` 해시태그로 슬롯 고정 |
| 자동 롤백 분산 락 | `ff:lock:rollback:{flagKey}` | String (`instanceId`) | 3s (`PX 3000`) | 다중 인스턴스 중복 실행 방지 |
| 장애 주입 설정 (데모/테스트용) | `ff:fault:{flagKey}` | String (JSON) | 없음 (명시적 변경/삭제) | 다중 인스턴스 간 동일 장애 주입 |

---

## 5. API 계약 명세

기존 `more-naive` 백엔드 규칙(`/api/tests` 유지, 오류 응답 `{"message": "..."}`, Swagger `*ControllerDocs`)을 따르되, 관리 API는 핵심 시나리오에 필요한 최소 범위로 유지합니다.

### 5.1 플래그 관리 API (`/api/feature-flags`)

- `POST /api/feature-flags` — 플래그 생성 (`201 Created`)
  - 필수: `flagKey`, `rolloutPercentage` (`0..100`)
  - 선택(기본값): `description` (`""`), `autoRollbackEnabled` (`true`), `errorRateThreshold` (`0.2`), `minSampleSize` (`20`), `windowSeconds` (`10`)
- `GET /api/feature-flags` — 목록 조회 (`200 OK`, `flagKey` 오름차순 배열)
- `GET /api/feature-flags/{flagKey}` — 상세 조회 (`200 OK` / `404 Not Found`)
- `PUT /api/feature-flags/{flagKey}` — 비율(`0~100`) 및 롤백 정책 수정 (`200 OK` / `404 Not Found`)
  - DB 업데이트(`version + 1`) → Redis L2 캐시 갱신 → Redis Pub/Sub 발행
  - `AUTO_ROLLBACK` 상태에서 `rolloutPercentage > 0`으로 변경 시 `status = ACTIVE`, `metrics_reset_at = NOW()`로 복구
- `DELETE /api/feature-flags/{flagKey}` — 테스트 정리용 삭제 (`204 No Content`, 캐시/장애주입 키 정리 + Pub/Sub 발행)
- `GET /api/feature-flags/{flagKey}/metrics` — 현재 윈도우 `v2` 성공/실패/에러율 조회 (`200 OK`)

#### 공통 응답 스키마 — `FeatureFlagResponse`
```json
{
  "flagKey": "checkout-v2",
  "description": "결제 신규 로직 전환",
  "rolloutPercentage": 50,
  "status": "ACTIVE",
  "autoRollbackEnabled": true,
  "errorRateThreshold": 0.2,
  "minSampleSize": 20,
  "windowSeconds": 10,
  "lastRollbackReason": null,
  "lastRollbackAt": null,
  "version": 2,
  "createdAt": "2026-11-30T12:00:00Z",
  "updatedAt": "2026-11-30T12:00:05Z"
}
```

---

### 5.2 대상(Demo) API — `v1` / `v2` 분기 엔드포인트

클라이언트는 피쳐플래그 키를 알지 못한 채 **동일한 단일 엔드포인트**만 호출합니다. 서버 내부에서 사전에 지정된 플래그 키(기본값: `demo-v2-rollout`, 설정으로 변경 가능)를 Feature Flag 모듈에 조회해 `v1` 또는 `v2` 로직으로 라우팅합니다.

#### `GET /api/demo`
- **응답**
  - `v1` / `v2` 정상 실행 (`200 OK`):
    ```json
    {
      "version": "v1",
      "servedAt": "2026-11-30T12:00:05Z"
    }
    ```
  - `v2` 장애 발생 (**요청 단위 폴백 없음**, `503 Service Unavailable`):
    ```json
    {
      "message": "Simulated v2 backend failure",
      "version": "v2"
    }
    ```
  - 내부 플래그가 아직 생성되지 않은 경우: 안전하게 `v1`(`0%`)으로 동작

---

### 5.3 장애 주입 (Fault Injection) API

자동 롤백 시나리오를 로컬 및 배포된 k8s 환경에서 k6로 재현하기 위한 제어 엔드포인트입니다. 대상은 `GET /api/demo`의 `v2` 경로입니다.

- `PUT /api/demo/fault` — `{"failureRate": 1.0, "latencyMs": 0}` (`0.0 ~ 1.0`, `>= 0`) → `200 OK`
- `GET /api/demo/fault` — 현재 장애 주입 설정 조회 (`200 OK`)

---

## 6. 장애 시나리오 및 트레이드오프 (회고/면접 대비)

| 시나리오 | 설계 대응 및 트레이드오프 |
| --- | --- |
| **Redis 일시 장애** | 읽기 경로는 L1 캐시 유지(stale 허용), L1 miss 시 DB 직접 조회로 fallback. 메트릭 기록 실패는 요청을 실패시키지 않고 Fail-open 로깅. |
| **Pub/Sub 메시지 유실** | Redis Pub/Sub은 영속 큐가 아니므로 순간 단절 시 유실 가능. L1 로컬 캐시 TTL(30초)로 최대 30초 내 자동 수렴. |
| **다중 서버 동시 자동 롤백 경합** | Redis 분산 락(`SET NX PX`) + DB `version` 조건부 업데이트로 단일 롤백 보장. |
| **Cache Stampede (Hot Flag 만료)** | TTL jitter(0~10초) + Caffeine `get(key, loader)` 단일 로더로 동일 JVM 내 동시 조회 병합. |
| **자동 롤백 직후 수동 복구** | `metrics_reset_at` 이후 버킷만 합산하여 직전 장애 데이터로 즉시 재롤백되는 루프 방지. |
| **요청 단위 폴백 대신 중앙 자동 롤백** | 요청 단위 폴백은 `v2` 장애를 숨기거나 `v1+v2` 이중 부하를 유발할 수 있음. 일정 샘플 실패를 관측한 뒤 중앙에서 전체 트래픽을 `0%`로 차단하는 편이 운영 가시성과 부하 제어에 유리. |
