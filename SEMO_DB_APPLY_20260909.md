# 세모동 개발 DB 증분 적용 — 2026-09-09

사용자의 DB 적용 요청에 따라 현재 프로젝트의 `SEMO_DB_URL`과 IDE `dev` 연결이 가리키는 **`kimd0.iptime.org:23306 / SEMO`**에 반영했다. MySQL은 8.0.32이며 별도 운영 연결의 적용 기록은 아니다.

## 결과

| 항목 | 적용 전 | 적용 후 | 추가 |
|---|---:|---:|---:|
| 테이블 | 68 | 121 | 53 |
| 기능 카탈로그 | 14 | 29 | 15 |
| 권한 카탈로그 | 43 | 73 | 30 |
| 위젯 카탈로그 | 16 | 20 | 4 |
| 전체 행 | 729 | 778 | 49 |

기존 68개 테이블의 컬럼·인덱스·제약과 729개 행을 모두 보존했다. 기존 카탈로그 행도 변경하지 않았으며 모임 활성화, 직책·권한 배정과 위젯 배치는 그대로다. 새 기능은 카탈로그에서 선택 가능한 상태이고 신규 기능의 모임별 활성화 행은 0개다. 신규 업무 테이블 53개도 모두 비어 있다.

## 적용 파일

`src/main/resources/db/ddl/`의 아래 13개 파일을 순서대로 실행했다.

1. `semo_equipment_reservation_apply.sql`
2. `semo_documents_lostfound_apply.sql`
3. `semo_groupbuy_apply.sql`
4. `semo_consumables_apply.sql`
5. `semo_maintenance_apply.sql`
6. `semo_duties_apply.sql`
7. `semo_carpool_apply.sql`
8. `semo_mentoring_apply.sql`
9. `semo_benefits_apply.sql`
10. `semo_sponsorships_apply.sql`
11. `semo_volunteer_hours_apply.sql`
12. `semo_lockers_apply.sql`
13. `semo_qualifications_apply.sql`

그 뒤 `src/main/resources/db/seed/`의 `semo_more_operations_seed.sql`과 소모품부터 활동 자격까지 10개 기능별 seed를 한 트랜잭션으로 실행했다. 기존 행을 덮어쓰는 UPDATE·DELETE나 전체 스키마 재생성 DDL은 실행하지 않았다. 증분 파일은 다른 환경의 적용과 재실행을 위해 유지한다.

## 검증

- 적용 전 전체 논리 백업을 만들고 완료 표시·파일 크기·SHA-256을 확인했다. 별도 스키마 백업을 같은 MySQL의 임시 스키마에 복원한 후, 24개 증분 파일의 최초 실행과 재실행을 모두 통과했다.
- 적용 직전에 기존 데이터 비교값이 백업 당시와 동일함을 확인했다. 적용 후에는 기존 행의 컬럼별 값에서 계산한 해시와 테이블별 행 수를 대조했다. 기존 카탈로그 행은 그대로이며 새 카탈로그 행 49개만 추가됐다.
- 실제 세모동의 신규 53개 테이블·698개 컬럼·159개 외래 키·강제 적용되는 CHECK 99개와 인덱스·키 정의를 MySQL 사전 검증 결과와 대조했다.
- 신규 카탈로그 값이 검토한 seed와 같고, 기존 활성화·위임·위젯 배치가 보존됨을 포함해 **161개 검사**를 통과했다. IDE의 별도 연결에서도 테이블121·기능29·권한73·위젯20을 재확인하고 스키마 메타데이터를 갱신했다.
- 기계 판독 검증 기록(당시 로컬 산출물: `artifacts/db-apply-20260909/verification.json`, Git에 포함하지 않음)에 SQL 파일 해시와 전후 집계를 보관한다. 원본 백업과 상세 비교 자료는 저장소 밖의 접근 제한 디렉터리에 보관한다.
- 검증용으로 생성한 임시 스키마와 임시 접속 설정 파일을 제거했다. 세모동의 최종 테이블·카탈로그 수를 다시 확인했다.

## 백업과 범위

백업 디렉터리: `/Users/harry/.codex/backups/semo/20260909-083356/`

- `SEMO-before.sql`: 전체 논리 백업, 239,848바이트
- SHA-256: `ab5542f9aa278a2137ac222241a371e8d184d3691d3a48607443dc4da9b92283`
- `SEMO-schema-before.sql`: 사전 검증에 복원한 스키마 정의
- `verification.json`: 실제 적용과 보존 검증 결과

전체 데이터 복원 훈련이나 MySQL에서의 비즈니스 API·경합 검증을 추가 수행한 기록은 아니다. 애플리케이션 재시작·배포·커밋은 이번 DB 적용에 포함하지 않았다.
