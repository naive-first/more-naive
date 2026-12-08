# k6 테스트

| 스크립트 | 확인하는 것 |
|---|---|
| `e2e-functional-test.js` | 관리 API, 0%·100%·50% 분배, 다른 서버로 2초 안에 전파 |
| `auto-rollback-test.js` | 장애 주입 → 503 → 5초 안에 자동 0% → 전부 v1 → 장애 해제 후 다시 켜도 재롤백 없음 |
| `load-test.js` | 읽기 `TARGET_RPS`(기본 2500)에서 p95 < 50ms, 쓰기 p95 < 200ms, 실패율 < 1% |

## 환경변수

| 이름 | 기본값 | 설명 |
|---|---|---|
| `BASE_URL` | `http://localhost:8080` | 주 서버 (prod는 `/backend`까지 포함) |
| `SECONDARY_BASE_URL` | `BASE_URL` | 전파 확인용 다른 서버 |
| `TARGET_RPS` | `2500` | 부하 테스트 읽기 요청 수/초 |
| `WRITE_RPS` | `5` | 부하 테스트 쓰기 요청 수/초 (한 번에 하나씩) |
| `DURATION` | `30s` | 부하 테스트 시간 |
| `FAILURE_RATE` | `0.5` | 자동 롤백 테스트 장애 비율 |

## 로컬 실행

앱 두 대를 8080, 8081로 띄운 뒤 실행한다.

```sh
SECONDARY_BASE_URL=http://localhost:8081 k6 run tests/k6/e2e-functional-test.js
SECONDARY_BASE_URL=http://localhost:8081 k6 run tests/k6/auto-rollback-test.js
SECONDARY_BASE_URL=http://localhost:8081 k6 run tests/k6/load-test.js
```

세 스크립트 모두 `demo-v2-rollout` 플래그와 장애 설정을 바꾸고 끝나면 지운다.
