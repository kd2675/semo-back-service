# 세모동 · 세상 모든 동호회

서비스 이름은 **세모동**입니다. 기존 `semo` 저장소·패키지·API·DB·OAuth 식별자와 자산 URL은 호환성을 위해 유지합니다. 브랜드 원본과 적용 기준은 [프론트 브랜드 가이드](../semo-front-service/SEMO_BRAND_GUIDE.md)를 따릅니다.
활동 지역은 행정안전부 무료 공공데이터로 생성한 `src/main/resources/club/korea-regions.json`을 사용합니다. 새 선택은 현행 코드만 허용하고 기존 모임의 폐지 코드는 조회·지역 외 정보 수정에 보존합니다. 갱신 명령, API 인증키 설정과 백엔드 우선 배포 순서는 [지역 데이터 가이드](../semo-front-service/SEMO_REGION_GUIDE.md)를 따릅니다.

## 로컬 환경 파일

이 프로젝트의 `.env.example`/`.env`로 `SEMO_DB_*`, `SEMO_AUTH_BASE_URL`, `IMAGE_BACK_BASE_URL`, `ATTACHMENT_INTERNAL_TOKEN`을 설정합니다. 첨부파일 토큰은 image 서버와 맞춥니다.

전체 포트·프로필·설정 검증은 워크스페이스의 [로컬 환경 가이드](../LOCAL_DEVELOPMENT.md)를 따릅니다. 기존 개인 환경 파일은 덮어쓰지 않습니다.

`semo-back-service`는 세모동의 실제 백엔드 서비스입니다. 현재 코드는 인증 셸이나 스캐폴드 수준이 아니라, 클럽 운영과 `/more` 기능 모듈이 DB와 연결된 상태를 전제로 움직입니다.

## 내 메뉴 프리셋

- `GET/POST /api/semo/v1/menu-presets`, `DELETE /api/semo/v1/menu-presets/{presetId}`
- 로그인한 계정의 이름별 활성 기능·순서 스냅샷입니다. 계정당 최대 20개, 이름 1~40자이며 다른 계정의 프리셋 조회·삭제는 불가능합니다.
- 저장·삭제는 모임 설정을 바꾸지 않습니다. 적용은 기존 관리자 전용 `PUT /clubs/{clubId}/features`로 처리하여 권한·의존성·가입 정책을 재검증합니다.
- DDL: `src/main/resources/db/ddl/semo_ddl_all.sql`의 `menu_preset` 생성문. 기존 DB에는 전체 초기화 SQL을 실행하지 않고 이 생성문만 적용합니다. 2026-09-07 원격 SEMO DB에 추가 완료했으며 새 API 사용에는 백엔드 재시작/배포가 필요합니다.
- 단위/통합 검사: `./gradlew :semo-back-service:test --tests '*MenuPresetServiceTest'`
- HTTP·동시 요청 검사: `./gradlew :semo-back-service:journeyServer` 실행 후 `node scripts/verify-menu-presets.mjs`. 폐기 가능한 H2 서버인지 먼저 확인하며, 원격 DB에 테스트 계정이나 프리셋을 작성하지 않습니다.
- 프론트 동선과 상세 계약: [SEMO_MORE_FEATURE_GUIDE.md](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)의 ‘내 메뉴 프리셋’ 절.

## Code Truth Summary

- 핵심 도메인
  - `profile`
  - `club`
  - `join request`
  - `club feature activation`
  - account-owned menu presets (`menu_preset`)
  - `dashboard widgets`
  - `notice`
  - `board read status`
  - `schedule`
  - `poll`
  - member activity
  - schedule attendance
  - `finance`
  - `tournament`
  - `bracket`
  - `role management`
  - `admin activity log`
  - operating term / handover
  - decision log
  - persistent notification
  - common resource attachment
- 인증 방식
  - `local-direct`: 세모동 프론트가 access token의 사용자 이름/식별자/역할 헤더를 전달
  - `local`: Cloud Gateway가 JWT를 검증하고 사용자 식별 헤더를 재주입
  - 두 모드 모두 `UserContextArgumentResolver`에서 동일한 `UserContext`로 복원
  - 컨트롤러는 `UserContext` 기반으로 `USER` 권한을 검사하며 공통 권한 계층상 `ADMIN`도 허용
  - 전역 `ADMIN`의 로그인 허용과 클럽 `OWNER`/`ADMIN` 권한은 분리하며, 클럽 운영 권한은 멤버십으로 판정
- 이미지 처리
  - 프론트/이미지 서버에서 임시 업로드
  - 백엔드는 `ImageFinalizeClient`로 `/files/finalize` 호출
  - DB에는 `fileName` 중심으로 저장하고 URL은 `ImageFileUrlResolver`가 조합
  - 기존 모임의 `PATCH /clubs/{clubId}/admin/settings`도 대표 사진 추가·교체(`fileName`)·연결 제거(`removeImage`)를 지원합니다. 기존 `club.image_file_name`을 사용하므로 DB 변경은 없으며, 상세 계약은 프론트 [기능 가이드](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)의 모임 정보 수정을 따릅니다. 모임 탐색·소개 응답에도 원본·썸네일 URL을 제공합니다.
- 첨부파일 처리
  - 프론트는 이미지 서버의 `/upload/temp-file`에 임시 업로드
  - 백엔드는 동일한 `ATTACHMENT_INTERNAL_TOKEN`으로 이미지 서버의 내부 확정 API를 호출
  - `resource_attachment` 저장 커밋 후 확정 표식을 제거하고, 롤백 시 파일을 보상 삭제
  - 프로세스 중단으로 표식이 남으면 조정 작업이 DB 행 존재 여부에 따라 확정 또는 고아 삭제
  - 다운로드는 공개 이미지 URL이 아니라 세모동의 권한 검사 API를 거쳐 프록시
  - 소프트 삭제 파일은 감사·보존 정책에 따라 물리 보존
- 응답 계약
  - 성공 응답은 `web-common-core`의 `ResponseDataDTO`
  - 에러 응답은 `web-common-core`의 `ResponseErrorDTO`
  - `semo` 커스텀 에러 바디가 아니라 공통 `{ success, code, message }` 래퍼를 기준으로 맞춥니다.

## Stack

- Java `21`
- 루트 Gradle Wrapper `9.2.1` 기준으로 워크스페이스 모듈 명령 실행
- 서비스 단독 Gradle Wrapper `9.3.0`
- Spring Boot 플러그인 `4.0.2`, 서비스 런타임 BOM `4.0.8`
- Spring Cloud BOM `2025.1.3`
- Spring Web, Validation, Data JPA, Actuator, Cache
- OpenFeign + Eureka Client
- MySQL Connector/J `8.3.0`
- H2 test runtime
- Caffeine Cache
- Lombok `1.18.30`

## Internal / External Dependencies

### Internal modules
- `:web-common-core`
- `:auth-common-core`

### Runtime integrations
- `cloud-back-server`
  - 인증 헤더 전달 주체
- `eureka-back-server`
  - 서비스 등록/발견
- `image-back-server`
  - 이미지 확정 API `/files/finalize`
  - 첨부 임시 업로드와 내부 확정·확인·조회·고아 정리 API
- MySQL
  - 운영 데이터 저장소

## Profiles and Ports

| Profile | Port |
|---|---:|
| `local-direct` | `20280` |
| `local` | `20280` |
| `dev` | `20280` |
| `prod` | `10280` |
| `test` | `30280` |

- 기본 profile: `local-direct`
- `local-direct`는 `local` DB 설정을 재사용하면서 Eureka 등록/탐색을 끄고 `127.0.0.1`에만 바인딩한 뒤 `SEMO_AUTH_BASE_URL`로 auth 서버를 직접 찾습니다.
- Cloud Gateway/Eureka 경유가 필요하면 기존 `local` profile을 사용합니다.
- 테스트 profile: H2 in-memory datasource 사용
- 로컬 기본 포트는 SEMO `20280`, Muse `20281`로 분리돼 있습니다. 다른 프로필로 함께 실행할 때는 각 `server.port`를 확인합니다.

## Related Docs

공개 범위·초대코드 가입과 현재 구현의 확인 범위는 [가입 정책](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md#membership-entry-policy), 사용자 흐름 개선 후보는 [제품 검토](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md#review-priorities)를 따릅니다. 비공개 초대 가입을 미지원 제품 정책으로 해석하지 않으며, 아래 공개 탐색 API의 제한과 구분합니다.

- `AGENTS.md`
- `../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md`

## 메소드 설명 주석

메소드 주석은 태그 없는 한국어 일반 텍스트를 `/** ... */` 블록으로 작성하고 어노테이션 바로 위에 둡니다. HTML·Javadoc 태그는 사용하지 않습니다. 역할 요약 한 문장, 처리 규칙, 필요한 경우 주의사항 순서를 유지합니다.

```java
/**
 * 일정의 빈자리에 맞춰 대기자의 참석을 확정한다.
 *
 * 처리 규칙: 기존 대기 순서대로 배정하고 상태 변경과 알림을 함께 저장한다.
 *
 * 주의: 호출자는 일정 행 잠금을 보유하고 같은 트랜잭션을 유지해야 한다.
 */
```

- 작성 대상: 권한 경계, 상태 전환, 잠금·트랜잭션, 중복 요청 처리, 버전·이력 보존, 외부 연동·실패 보상, 복잡한 조회·집계·반복 계산을 담당하는 메소드입니다. private 메소드도 같은 기준을 적용합니다.
- 처리 규칙에는 실제 코드의 전제·조건·부수효과를 적습니다. 주의사항에는 호출자가 보장할 잠금·인가, 비슷한 상태와의 차이, 반환값의 한계를 적고 필요 없으면 생략합니다.
- 매개변수·반환값·예외의 의미가 시그니처로 충분하지 않으면 처리 규칙이나 주의사항에 일반 문장으로 설명합니다. 단순 getter·setter·DTO 변환·서비스 호출 전달에 이름을 반복하는 주석을 일괄 추가하지 않습니다.
- 메소드 내부의 `//` 주석은 잠금 순서, 재시도 복구, 커밋 후 처리처럼 해당 위치에 둔 이유가 필요한 부분에만 작성합니다. 구현 순서를 그대로 번역하지 않습니다.
- 로직을 바꿀 때 관련 주석도 함께 갱신합니다. 현재 동작과 향후 설계를 혼합하거나 존재하지 않는 권한·동시성 보장을 적지 않습니다.

주석 정비 시 Java 문자열·어노테이션·본문 변경 여부를 비교하고 `./gradlew :semo-back-service:compileJava`로 검증합니다. 주석만 변경한 작업은 DB나 실행 중인 서비스에 적용할 항목이 없습니다.

## Package Map

- `src/main/java/semo/back/service/common`
  - config, datasource, exception, logback, util
- `src/main/java/semo/back/service/database/pub`
  - JPA entity, repository, datasource config
- `src/main/java/semo/back/service/feature/profile`
- `src/main/java/semo/back/service/feature/club`
- `src/main/java/semo/back/service/feature/clubfeature`
- `src/main/java/semo/back/service/feature/dashboard`
- `src/main/java/semo/back/service/feature/notice`
- `src/main/java/semo/back/service/feature/contentread`
- `src/main/java/semo/back/service/feature/schedule`
- `src/main/java/semo/back/service/feature/poll`
- `src/main/java/semo/back/service/feature/finance`
- `src/main/java/semo/back/service/feature/tournament`
- `src/main/java/semo/back/service/feature/bracket`
- `src/main/java/semo/back/service/feature/position`
- `src/main/java/semo/back/service/feature/activity`
- `src/main/java/semo/back/service/feature/attachment`
- `src/main/java/semo/back/service/feature/notification`
- `src/main/java/semo/back/service/feature/handover`
- `src/main/java/semo/back/service/feature/decision`

## 세모동 Modular Pattern

`semo`는 기능의 데이터·권한 경계를 분리하되, 프론트 진입 화면까지 기능 key와 일대일로 만들지는 않습니다.

- 기능 카탈로그: `feature_catalog`
- 클럽별 활성화: `feature_activation`
- 기능별 권한 카탈로그: `feature_permission_catalog`
- 홈 위젯 카탈로그: `dashboard_widget_catalog`
- 기능 전용 테이블 예시
  - `club_schedule_event`, `club_event_participant`
  - `finance_obligation`, `finance_payment`
  - `tournament_record`, `tournament_application`, `tournament_roster_member`, `tournament_schedule_slot`
  - `bracket_record`, `bracket_participant`
  - `club_schedule_event`, `club_schedule_vote`, `club_schedule_vote_option`

독립적인 운영 흐름이 있는 기능은 아래 경로를 따릅니다.

- 유저: `/clubs/{clubId}/more/<feature>`
- 관리자: `/clubs/{clubId}/admin/more/<feature>`

공지 API는 게시판, 일정·투표·참석 API는 캘린더 대표 화면에서 함께 사용합니다. 기능 활성화와 권한 판정은 각각의 feature key를 유지하며, 기존 `/more` 프론트 URL은 호환용 redirect로 남깁니다.

## Main API Map

### Profile
- `GET /api/semo/v1/profile/summary`
- `POST /api/semo/v1/profile/initialize`

### Club / membership
- `POST /api/semo/v1/clubs`
- `GET /api/semo/v1/clubs/my`
- `GET /api/semo/v1/clubs/discover`
- `GET /api/semo/v1/clubs/{clubId}`
- `GET /api/semo/v1/clubs/{clubId}/board`
- `GET /api/semo/v1/clubs/{clubId}/profile`
- `PUT /api/semo/v1/clubs/{clubId}/profile`
- `POST /api/semo/v1/clubs/{clubId}/join-requests`
- `DELETE /api/semo/v1/clubs/{clubId}/join-requests/me`
- `GET /api/semo/v1/clubs/{clubId}/admin/join-requests`
- `PUT /api/semo/v1/clubs/{clubId}/admin/join-requests/{clubJoinRequestId}/review`
- `GET /api/semo/v1/clubs/{clubId}/admin/members`
- `PUT /api/semo/v1/clubs/{clubId}/admin/members/{clubMemberId}/role`
- `PUT /api/semo/v1/clubs/{clubId}/admin/members/{clubMemberId}/status`
- `POST /api/semo/v1/clubs/{clubId}/admin/members/{clubMemberId}/approve`
- `PUT /api/semo/v1/clubs/{clubId}/admin/members/{clubMemberId}/positions`
- `POST /api/semo/v1/clubs/{clubId}/admin/more/roles/assignments/preview`
- `PUT /api/semo/v1/clubs/{clubId}/admin/more/roles/assignments`

직책 배정 미리보기와 일괄 적용은 `ClubPositionAssignmentService`가 담당합니다. 최대 50명의 추가/해제 직책만 전달하며 기존의 다른 직책을 보존합니다. 서버가 계산한 `revision`을 적용 요청에 포함하고, 클럽 행 잠금 안에서 최신 권한·회원 상태·직책 구성을 다시 확인합니다. 변경되었으면 409, 유효하면 배정과 보유 이력을 한 트랜잭션으로 처리합니다. 기존 전체 목록 교체 API는 호환용이며 새 화면은 미리보기/일괄 적용 계약만 사용합니다. 기존 테이블을 사용하므로 새 DDL은 없습니다.

격리 HTTP 검증: 루트에서 `./gradlew :semo-back-service:journeyServer` 실행 후 이 디렉터리에서 `node scripts/verify-position-assignments.mjs`. 스크립트는 루프백 H2 테스트 서버의 표식을 확인한 뒤 테스트 모임을 생성합니다. 원격 DB와 실제 OAuth 인증은 검증 범위가 아닙니다.

2026-09-08 검증: 모듈 전체 테스트 389개 통과(직책 서비스 30개, 활동 로그 콜백 3개 포함). 새 서버로 재시작한 뒤 25개 HTTP 요청 검증 통과. 프론트와 연결한 브라우저에서 생성 후 배정, 회원별 부여·해제, 두 담당자 교체, 탭 이동 시 선택 유지와 미저장 닫기 확인을 검증했습니다. 390px 모바일에서 가로 넘침이 없음을 확인했습니다.

실패 활동 로그는 원래 트랜잭션의 `afterCompletion` 이후 기존 `REQUIRES_NEW` 기록기를 호출합니다. 클럽 잠금을 보유한 채 FK가 있는 로그를 별도 트랜잭션에 삽입하는 잠금 대기를 피하기 위한 순서입니다. 근거: [MySQL FK 검사 잠금](https://dev.mysql.com/doc/refman/8.0/en/innodb-locks-set.html), [Spring 트랜잭션 완료 콜백](https://docs.spring.io/spring-framework/docs/current/javadoc-api/org/springframework/transaction/support/TransactionSynchronization.html). H2와 콜백 테스트는 원격 MySQL 동시성 재현을 대체하지 않습니다.

회원·직책·임기 집행부 경계:

- `club_member.role_code`는 `OWNER`/`ADMIN`/`MEMBER` 클럽 접근 등급입니다. 일반 변경 API는 `ADMIN`과 `MEMBER`만 전환하며 OWNER 이전은 지원하지 않습니다.
- `club_position`과 `club_member_position`은 현재 업무 직책과 배정입니다. 직책 구성과 배정 자체는 OWNER/ADMIN만 관리하며 `ROLE_MANAGEMENT`는 꺼서 인가가 사라질 수 없는 핵심 운영 기능입니다.
- 직책 설정 API의 쓰기 계약은 원자 권한 배열이 아니라 기능별 운영 수준과 추가 승인 권한입니다. 이 사용자 의도는 `club_position_feature_grant`와 `club_position_sensitive_grant`에 저장하고, 서버가 실제 액션 권한을 `club_position_permission`으로 투영합니다.
- 인가 코드는 타입이 있는 `ClubCapability`와 한 번의 배정-직책-권한 조인 조회를 사용합니다. 기존 `club_position_permission`은 런타임 인가와 감사 호환을 위한 투영 테이블이며 프론트 쓰기 모델이 아닙니다.
- `ClubPositionAccessPolicy.policyVersion`이 바뀌어도 기존 투영 권한은 자동 확대하지 않습니다. 화면에 정책 업데이트를 알리고 관리자가 명시적으로 적용할 때만 새 조합으로 다시 투영합니다.
- 기존 비표준 원자 권한 조합은 `LEGACY_CUSTOM`으로 읽고 관리자가 표준 운영 수준을 선택하기 전까지 그대로 보존합니다. 정책에 등록되지 않은 신규 액션 권한도 자동 위임하지 않습니다.
- 직책 수정은 `club_position.version`의 낙관적 잠금 값을 요구하여 두 관리자의 덮어쓰기를 막습니다.
- 직책 사용 종료는 물리 삭제가 아니라 비활성화이며 현재 배정과 열린 이력을 종료합니다. 과거 이력, 권한 구성, 인수인계 FK는 보존합니다.
- `club_term_executive_assignment`는 임기별 집행부 스냅샷이며 현재 권한을 부여하지 않습니다.

### Feature activation / dashboard
- `GET /api/semo/v1/clubs/{clubId}/features`
- `PUT /api/semo/v1/clubs/{clubId}/features`
- `GET /api/semo/v1/clubs/{clubId}/dashboard/widgets`
- `GET /api/semo/v1/clubs/{clubId}/admin/dashboard/widgets/editor`
- `PUT /api/semo/v1/clubs/{clubId}/admin/dashboard/widgets/layout`

### Notice / board read
- `GET /api/semo/v1/clubs/{clubId}/board/notices`
- `GET /api/semo/v1/clubs/{clubId}/board/notices/{noticeId}`
- `POST /api/semo/v1/clubs/{clubId}/board/notices`
- `PUT /api/semo/v1/clubs/{clubId}/board/notices/{noticeId}`
- `DELETE /api/semo/v1/clubs/{clubId}/board/notices/{noticeId}`
- `POST /api/semo/v1/clubs/{clubId}/board/items/{boardItemId}/read`
- `GET /api/semo/v1/clubs/{clubId}/board/items/{boardItemId}/read-status`

### Schedule / poll / attendance
- `GET /api/semo/v1/clubs/{clubId}/schedule`
- `GET /api/semo/v1/clubs/{clubId}/schedule/events/{eventId}`
- `POST /api/semo/v1/clubs/{clubId}/schedule/events`
- `PUT /api/semo/v1/clubs/{clubId}/schedule/events/{eventId}`
- `DELETE /api/semo/v1/clubs/{clubId}/schedule/events/{eventId}`
- `PUT /api/semo/v1/clubs/{clubId}/schedule/events/{eventId}/participation`
- `GET /api/semo/v1/clubs/{clubId}/schedule/attendance/summary`
- `GET /api/semo/v1/clubs/{clubId}/schedule/events/{eventId}/attendance`
- `PUT /api/semo/v1/clubs/{clubId}/schedule/events/{eventId}/attendance/{clubProfileId}`
- `GET /api/semo/v1/clubs/{clubId}/schedule/votes/{voteId}`
- `POST /api/semo/v1/clubs/{clubId}/schedule/votes`
- `PUT /api/semo/v1/clubs/{clubId}/schedule/votes/{voteId}`
- `DELETE /api/semo/v1/clubs/{clubId}/schedule/votes/{voteId}`
- `PUT /api/semo/v1/clubs/{clubId}/schedule/votes/{voteId}/selection`
- `PUT /api/semo/v1/clubs/{clubId}/schedule/votes/{voteId}/close`
- `GET /api/semo/v1/clubs/{clubId}/schedule/votes/summary`

일정 참석 응답과 실제 출석은 `club_event_participant`에서 함께 관리합니다. `participation_status`는 `GOING`, `NOT_GOING`, `CANCELED`, 실제 `attendance_status`는 `PRESENT`, `LATE`, `ABSENT`, `EXCUSED`를 사용합니다. 실제 출석에는 확인자, 확인 시각, 운영 메모가 함께 저장되며 `ATTENDANCE_MANAGE` 권한을 직책에 위임할 수 있습니다.

### More summary / preference

More 요약은 접근·기능·선호 설정을 짧은 읽기 트랜잭션으로 조회한 뒤 기능별 독립 트랜잭션으로 처리 건수를 집계합니다. 전체 요청을 감싸는 트랜잭션이 연결을 점유하지 않으며, 한 기능의 DB 조회 실패는 해당 기능의 `queueAvailable=false`로만 반환합니다.

- `GET /api/semo/v1/clubs/{clubId}/more/summary`
  - 활성 기능의 실제 정렬 순서, 사용자/운영 capability, 기능별 미처리·지연 건수, 즐겨찾기와 최근 사용 시각을 반환
- `PUT /api/semo/v1/clubs/{clubId}/more/preferences/{featureKey}`
  - 활성 기능의 개인 즐겨찾기 저장
- `POST /api/semo/v1/clubs/{clubId}/more/preferences/{featureKey}/usage`
  - 기능 진입 시 개인 최근 사용 시각 저장

선호 설정은 `club_more_preference`의 `(club_id, club_profile_id, feature_key)` 유일 키로 관리합니다. 최초 생성 경쟁도 같은 클럽 프로필 행을 잠근 뒤 처리해 중복 삽입을 방지합니다. 테이블 정의는 기준 DDL에 포함되어 있지만 현재 저장소에는 별도 `db/ops` 운영 반영 파일이 없습니다. 운영 DB 반영 시에는 기준 DDL 전체를 실행하지 말고 배포 대상 버전 간 스키마 차이로 검토된 마이그레이션을 별도로 준비합니다.

### Activity
- `GET /api/semo/v1/clubs/{clubId}/profile/activity`
  - 로그인한 활성 멤버가 자신이 수행한 활동만 커서 기반으로 조회
- `GET /api/semo/v1/clubs/{clubId}/admin/activity`
  - 클럽 관리자 감사 로그이며 기능 활성화 여부와 무관하게 항상 기록·조회

### Admin statistics

- `GET /api/semo/v1/clubs/{clubId}/admin/statistics?days=30&endDate=2026-09-09`
  - 활성 OWNER/ADMIN 전용. `days`는 7/30/90, 기준일은 한국 시간 어제까지이며 기본값은 30일/어제입니다.
  - 이전 같은 기간과 비교하는 가입·성공 활동·일정·업무 완료·통화별 수납 집계와 현재 멤버/대기·지연 항목을 반환합니다. 출석은 참석 신청과 구분한 실제 확인 기록입니다.
  - `ClubStatisticsRepository`의 DB 합계/일별 그룹 조회를 사용합니다. 목록 일부를 전체로 세거나 개인 목록을 브라우저에 내려보내 집계하지 않습니다. 기능 비활성화는 `null`, 정상 조회 결과 없음은 0/빈 목록으로 구분하며 응답은 `no-store`입니다.
  - 현재 원장의 조회 통계이며 영구 보고서 스냅샷이 아닙니다. 기록 정정 시 과거 기간 집계도 달라집니다. 지표 정의는 프론트 [SEMO_MORE_FEATURE_GUIDE.md](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)의 관리자 통계 계약을 따릅니다. 이번 API는 추가 DDL이 없습니다.
  - 검증: 루트에서 `./gradlew :semo-back-service:test --tests '*ClubStatisticsServiceTest'`, 폐기 가능한 H2 `journeyServer` 실행 후 앱 폴더에서 `node scripts/verify-club-statistics.mjs`.

### Notification / attachment
- `GET /api/semo/v1/notifications`
- `GET /api/semo/v1/notifications/summary`
- `PUT /api/semo/v1/notifications/{notificationId}/read`
- `PUT /api/semo/v1/notifications/read-all`
- `GET /api/semo/v1/clubs/{clubId}/attachments`
- `POST /api/semo/v1/clubs/{clubId}/attachments`
- `GET /api/semo/v1/clubs/{clubId}/attachments/{attachmentId}/download`
- `DELETE /api/semo/v1/clubs/{clubId}/attachments/{attachmentId}`

첨부 목록과 다운로드는 모두 대상 업무·재정·피드백·인수인계·결정 기록의 실제 권한을 다시 판정합니다. 이미지 서버의 `semo/attachments/**` 최종 파일은 공개 `/files`로 조회할 수 없으며 내부 토큰 요청만 허용합니다. `dev`와 `prod`에서는 세모동와 이미지 서버에 같은 `ATTACHMENT_INTERNAL_TOKEN`을 설정해야 합니다.

### Todo
- `GET /api/semo/v1/clubs/{clubId}/more/todos`
- `POST /api/semo/v1/clubs/{clubId}/more/todos/{todoItemId}/apply`
- `DELETE /api/semo/v1/clubs/{clubId}/more/todos/{todoItemId}/applications/me`
- `POST /api/semo/v1/clubs/{clubId}/more/todos/{todoItemId}/complete`
- `GET /api/semo/v1/clubs/{clubId}/admin/more/todos`
- `POST /api/semo/v1/clubs/{clubId}/admin/more/todos`
- `PUT /api/semo/v1/clubs/{clubId}/admin/more/todos/{todoItemId}`
- `PUT /api/semo/v1/clubs/{clubId}/admin/more/todos/{todoItemId}/status`
- `DELETE /api/semo/v1/clubs/{clubId}/admin/more/todos/{todoItemId}`
  - 실제 삭제가 아니라 `CANCELED` 상태로 보관

### Finance / tournament / bracket / role management
- `GET /api/semo/v1/clubs/{clubId}/more/finance`
- `GET /api/semo/v1/clubs/{clubId}/admin/more/finance`
- `GET /api/semo/v1/clubs/{clubId}/admin/more/finance/obligations`
- `GET /api/semo/v1/clubs/{clubId}/admin/more/finance/obligations/{obligationId}/payments`
- `POST /api/semo/v1/clubs/{clubId}/admin/more/finance/obligations`
- `PATCH /api/semo/v1/clubs/{clubId}/admin/more/finance/payments/{paymentId}/status`
- `DELETE /api/semo/v1/clubs/{clubId}/admin/more/finance/obligations/{obligationId}`
- `GET /api/semo/v1/clubs/{clubId}/more/tournaments`
- `GET /api/semo/v1/clubs/{clubId}/more/tournaments/{tournamentRecordId}`
- `POST /api/semo/v1/clubs/{clubId}/more/tournaments`
- `PUT /api/semo/v1/clubs/{clubId}/more/tournaments/{tournamentRecordId}`
- `PUT /api/semo/v1/clubs/{clubId}/more/tournaments/{tournamentRecordId}/cancel`
- `POST /api/semo/v1/clubs/{clubId}/more/tournaments/{tournamentRecordId}/applications`
- `DELETE /api/semo/v1/clubs/{clubId}/more/tournaments/{tournamentRecordId}/applications/me`
- `PUT /api/semo/v1/clubs/{clubId}/more/tournaments/{tournamentRecordId}/applications/{tournamentApplicationId}/review`
- `PUT /api/semo/v1/clubs/{clubId}/more/tournaments/{tournamentRecordId}/applications/{tournamentApplicationId}/operations`
- `POST /api/semo/v1/clubs/{clubId}/more/tournaments/{tournamentRecordId}/schedule-slots`
- `PUT /api/semo/v1/clubs/{clubId}/more/tournaments/{tournamentRecordId}/schedule-slots/{scheduleSlotId}`
- `DELETE /api/semo/v1/clubs/{clubId}/more/tournaments/{tournamentRecordId}/schedule-slots/{scheduleSlotId}`
- `GET /api/semo/v1/clubs/{clubId}/admin/more/tournaments`
- `PUT /api/semo/v1/clubs/{clubId}/admin/more/tournaments/{tournamentRecordId}/review`
- `DELETE /api/semo/v1/clubs/{clubId}/admin/more/tournaments/{tournamentRecordId}`
- `GET /api/semo/v1/clubs/{clubId}/more/brackets`
- `GET /api/semo/v1/clubs/{clubId}/more/brackets/{bracketRecordId}`
- `POST /api/semo/v1/clubs/{clubId}/more/brackets`
- `PUT /api/semo/v1/clubs/{clubId}/more/brackets/{bracketRecordId}`
- `PUT /api/semo/v1/clubs/{clubId}/more/brackets/{bracketRecordId}/submit`
- `GET /api/semo/v1/clubs/{clubId}/admin/more/brackets`
- `PUT /api/semo/v1/clubs/{clubId}/admin/more/brackets/{bracketRecordId}/review`
- `DELETE /api/semo/v1/clubs/{clubId}/admin/more/brackets/{bracketRecordId}`
- `GET /api/semo/v1/clubs/{clubId}/admin/more/roles`
- `POST /api/semo/v1/clubs/{clubId}/admin/more/roles`
- `GET /api/semo/v1/clubs/{clubId}/admin/more/roles/{clubPositionId}`
- `PUT /api/semo/v1/clubs/{clubId}/admin/more/roles/{clubPositionId}`
- `DELETE /api/semo/v1/clubs/{clubId}/admin/more/roles/{clubPositionId}`
- `GET /api/semo/v1/clubs/{clubId}/admin/operations-catalog`
- `POST /api/semo/v1/clubs/{clubId}/admin/operations-catalog/presets/{presetKey}/apply`
- `POST /api/semo/v1/clubs/{clubId}/admin/operations-catalog/templates/{templateKey}/apply`

대회 신청은 개인전 또는 팀 로스터를 저장하며 정원 초과 시 대기 순번을 부여합니다. 취소·반려로 자리가 생기면 가장 앞선 대기 신청을 자동으로 검토 대기로 올립니다. 참가 승인 시 `FINANCE`가 활성화된 유료 대회는 참가비 청구와 결제 원장을 한 번만 생성하고, 운영자는 코트 시간표·체크인·순위·결과 메모를 기록합니다.

운영 카탈로그의 프리셋은 기존 활성 기능을 보존하는 `MERGE`를 기본으로 기능 순서, 사용자 홈 위젯, 미생성 위임 직책과 권한을 함께 구성합니다. 운영 템플릿은 `TODO` 업무와 체크리스트를 실제 생성하며 필요한 도메인 기능이 비활성화된 경우 적용을 거부합니다.

## More 운영 도구

추가된 독립 기능은 공용물품 대여(`equipment`), 공간 예약(`reservations`), 문서 자료실(`documents`), 공동구매(`group-buy`), 분실물 찾기(`lost-found`)입니다. 각 API는 `/api/semo/v1/clubs/{clubId}/more/<slug>`와 `/admin/more/<slug>`를 사용합니다. 활성 회원의 본인 신청과 VIEW/MANAGE 운영 권한을 분리하며, 기능을 꺼도 원장은 보존합니다.

문서 자료실은 본문·HTTPS 참조 링크의 불변 발행본을 관리하며 파일 업로드는 포함하지 않습니다. 공동구매는 모집·신청·배부 기록이며 실제 결제·발주를 실행하지 않습니다. 카탈로그의 제품 경계와 권한·UI 계약은 [[SEMO_MORE_FEATURE_GUIDE.md](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)를 따릅니다.

소모품 재고(`CONSUMABLE_STOCK`, `consumables`)는 반환하지 않는 물품의 수량 원장입니다. 입고·실사 조정·회원 신청·지급·반려·본인 취소와 품목별 원장을 제공하며, 지급 시 재고를 차감합니다. `CONSUMABLE_VIEW`/`CONSUMABLE_MANAGE`로 운영 권한을 위임합니다. 순차 확장의 검증 결과는 [[SEMO_MORE_EXPANSION_PLAN.md](../semo-front-service/SEMO_MORE_EXPANSION_PLAN.md)](../semo-front-service/SEMO_MORE_EXPANSION_PLAN.md)에 기록합니다.

시설 점검·수리(`FACILITY_MAINTENANCE`, `maintenance`)는 점검 기한·결과와 고장 조치·복구 확인을 관리합니다. `MAINTENANCE_VIEW`/`MAINTENANCE_MANAGE` 운영 권한, 본인 신고·담당 티켓 범위, 시설/티켓 변경 번호와 멱등 작업 원장을 함께 검증합니다. 기능별 검증 완료 여부는 위 확장 기록을 확인합니다.

## Schema and Seed Files

2026-09-09 현재 프로젝트의 개발 연결(`kimd0.iptime.org:23306 / SEMO`)에 More 증분 DDL 13개·seed 11개를 적용했습니다. 테이블 68→121개, 기능 14→29개이며 기존 데이터·활성화·직책 배정을 보존했습니다. MySQL 사전 실행·재실행과 적용 후 161개 대조 결과는 [DB 적용 기록](SEMO_DB_APPLY_20260909.md)을 확인합니다. 다른 환경의 적용 여부와 애플리케이션 배포는 별도입니다.

- DDL source of truth
  - `src/main/resources/db/ddl/semo_ddl_all.sql`
  - 신규 환경과 전체 스키마 검증을 위한 기준 파일이며 운영 DB에 그대로 실행하는 배포 묶음이 아닙니다.
  - 활성·휴면 `club_member`에 `club_profile`이 반드시 존재하도록 레거시 누락 행을 보정하는 idempotent `INSERT ... LEFT JOIN` 구문을 포함합니다.
- Seed source of truth
  - `src/main/resources/db/seed/semo_seed_all.sql`
- 신규 More 운영 도구 적용 파일 (운영 DB 적용 여부는 별도 확인)
  - `src/main/resources/db/ddl/semo_equipment_reservation_apply.sql`
  - `src/main/resources/db/ddl/semo_documents_lostfound_apply.sql`
  - `src/main/resources/db/ddl/semo_groupbuy_apply.sql`
  - 위 3개 CREATE 묶음 후 `src/main/resources/db/seed/semo_more_operations_seed.sql`을 지정한 SEMO 스키마에서 실행합니다. 기존 기록을 삭제하지 않으며 재실행을 허용합니다. 기능·위젯은 기본 OFF이고 기존 직책에 권한을 자동 부여하지 않습니다.
  - 기준 `all` 파일에도 동일 테이블·카탈로그를 통합했습니다. 기존 DB에 `semo_ddl_all.sql`을 실행하면 스키마가 삭제되므로 증분 파일만 사용합니다.
  - 소모품 재고는 `src/main/resources/db/ddl/semo_consumables_apply.sql` 이후 `src/main/resources/db/seed/semo_consumables_seed.sql`을 적용합니다. 새 테이블 3개·기능 1개·권한 2개이며 기존 활성화·직책 부여·원장을 바꾸지 않습니다. 애플리케이션 롤백 시에도 원장을 보존합니다.
  - 시설 점검·수리는 `src/main/resources/db/ddl/semo_maintenance_apply.sql` 이후 `src/main/resources/db/seed/semo_maintenance_seed.sql`을 적용합니다. 새 테이블 5개·기능 1개·권한 2개이며 기존 활성화·권한 부여를 유지합니다. 점검·수리·멱등 원장을 롤백 시에도 보존합니다.
- 현재 유지되는 목적별 DDL
  - `src/main/resources/db/ddl/semo_growth_core_apply.sql`
  - 모임과 1:1인 상시 `club_growth_core` 테이블을 만들고 기존 모임을 원석 상태로 백필합니다. 누락·고아 건수가 0인지 확인한 뒤 애플리케이션의 bounded reconciler가 실제 원장 기록을 정책 V1 점수로 투영합니다.
  - `src/main/resources/db/ddl/semo_club_profile_backfill.sql`
  - 가입·가입 승인·멤버 상태 변경 쓰기를 일시 중지한 상태에서 실행하는 운영 데이터 보정입니다. 적용 전 누락 건수를 기록하고 적용 후 누락 건수가 0인지 확인한 뒤 애플리케이션을 배포하고 쓰기를 재개합니다.
  - `src/main/resources/db/ddl/semo_timeline_feature_remove.sql`
  - 폐기된 `TIMELINE` 카탈로그·활성화·권한 데이터만 외래 키 순서대로 제거
  - `src/main/resources/db/ddl/semo_schedule_attendance_integration.sql`
  - 일정 참가자 원장에 실제 출석 필드를 추가하고 event 연결이 있는 레거시 출석을 이관
  - 날짜만 가진 `attendance_session`/`attendance_checkin`은 임의로 일정에 연결하지 않고, 운영자가 임시 `semo_attendance_session_event_mapping`에 세션-일정 관계를 명시한 건만 이관
  - `invalid_session_event_mapping_count`, `unmapped_daily_checkin_count`, `unmapped_legacy_attendance_count`가 모두 0이고 백업·이관 행을 검증한 뒤에만 주석 처리된 레거시 테이블/컬럼 제거문을 별도로 실행

과거 문서에서 안내하던 `src/main/resources/db/ops/*.sql` 파일은 현재 저장소에 존재하지 않습니다. 재정·대회·할 일·결정 기능의 현재 스키마 계약은 기준 DDL에 통합되어 있으며, 운영 반영 파일명이나 적용 순서를 존재하지 않는 경로에서 추정하지 않습니다.

## Mandatory Growth Core

모임 생성은 `club`, OWNER `club_member`, `club_profile`과 함께 `club_growth_core` 원석 행을 같은 트랜잭션에서 저장합니다. 성장 코어는 feature activation이 아니며 별도 More API를 만들지 않습니다. 생성·내 모임·공개 탐색 응답의 `growthCore` 필드로 현재 소재, 다음 소재, `함께`·`운영`·`이어짐` 진행, 활성 멤버 수, 최근 활동 수준 `activityLevel` 0~4를 제공합니다. 프론트는 `activityLevel`을 반짝임 1~5개로, `memberCount`를 고정 크기 보석 하단의 규모 세모 0~5개로 표시합니다. `memberCount`는 성장 테이블에 중복 저장하지 않고 현재 `club_member` 원장에서 조회 시 집계합니다.

점수는 출석, 일정 투표, 게시판 읽음, 공지, 할 일, 피드백, 결정, 운영 임기와 인수인계 원장의 실제 상태를 단일 bounded 집계로 다시 계산합니다. 사람이 읽는 활동 로그 문구는 티어 근거로 사용하지 않습니다. 성공 활동 로그는 최근 14일 절대 활동 수준에만 사용합니다. 정책 V1의 구체적인 증거와 가중치, 비경쟁 원칙은 `semo-front-service/SEMO_MORE_FEATURE_GUIDE.md`의 모임 성장 코어 절을 기준으로 합니다.

현재 seed에는 아래 카탈로그 성격의 데이터가 포함됩니다.

- `feature_catalog`
  - `JOIN_REQUEST`
  - `NOTICE`
  - `ATTENDANCE`
  - `POLL`
  - `SCHEDULE_MANAGE`
  - `TOURNAMENT_RECORD`
  - `BRACKET`
  - `FINANCE`
  - `TODO`
  - `MEMBER_DIRECTORY`
  - `FEEDBACK`
  - `ROLE_MANAGEMENT`
  - `HANDOVER`, `DECISION_LOG`
  - `EQUIPMENT_RENTAL`, `SPACE_RESERVATION`, `DOCUMENT_LIBRARY`, `GROUP_BUY`, `LOST_FOUND`
- `feature_permission_catalog`
  - 공지, 투표, 일정 출석, 대회, 대진표, 재정 권한
- `dashboard_widget_catalog`
  - 공지, 보드 스트립, 일정 개요, 일정 인사이트, 투표 상태, 투표 펄스, 프로필, 출석 상태, 최근 출석, 재정 상태, 재정 요약, 대회 센터, 내 대회, 대진표 보드, 대진표 워크벤치 위젯

## Run

```bash
./gradlew :semo-back-service:bootRun
./gradlew :semo-back-service:bootRun --args='--spring.profiles.active=local-direct'
./gradlew :semo-back-service:bootRun --args='--spring.profiles.active=local'
./gradlew :semo-back-service:bootRun --args='--spring.profiles.active=dev'
./gradlew :semo-back-service:bootRun --args='--spring.profiles.active=prod'
```

## Verify

```bash
./gradlew :semo-back-service:compileJava
./gradlew :semo-back-service:test
./gradlew :semo-back-service:test --rerun-tasks
```

명령은 워크스페이스 루트 wrapper 기준입니다. 모듈에는 `gradle/wrapper`의 독립 wrapper도 있으므로 실행 위치와 버전을 확인합니다. 강제 테스트 재실행은 `--rerun-tasks`를 사용합니다.

## Test Coverage Snapshot

2026-09-21 전체 실행: `SPRING_PROFILES_ACTIVE=test ./gradlew :semo-back-service:test`에서 134개 테스트 클래스, 2,546개 테스트가 실패·오류·건너뜀 없이 통과했습니다(4분 10초). 누적 Spring/JPA 컨텍스트와 메모리 H2가 한 작업 JVM에 계속 남지 않도록 `forkEvery = 10`, `maxParallelForks = 1`, `maxHeapSize = '1g'`로 실행합니다. 작업 JVM 재시작 비용은 있지만 힙 증설 없이 이전 전체 실행의 메모리 부족을 재현하지 않았습니다. 이 설정은 테스트에만 적용되며 운영 런타임 설정은 아닙니다.

현재 `src/test/java` 기준으로 아래 테스트가 존재합니다.

- `profile`
- `club`
- `clubfeature`
- `attachment`
- `notification`
- `contentread`
- `dashboard`
- `feedback`
- `finance`
- `handover`
- `decision`
- `memberdirectory`
- `notice` 일부(permission/feed)
- `poll` 일부(permission)
- `position`
- `schedule`
- `activity`
- `todo`
- `tournament`
- `bracket`

상대적으로 공백이 큰 영역도 있습니다.

- 여러 컨트롤러의 상세 API 계약 테스트

## Coding Notes For This Codebase

- 모임 테마: `feature/appearance`, 테이블 `club_appearance`, 활성 멤버 GET `/api/semo/v1/clubs/{clubId}/appearance`, 운영자 PUT `/api/semo/v1/clubs/{clubId}/admin/appearance`. 기존 DB에는 `src/main/resources/db/ddl/semo_club_appearance_apply.sql`을 먼저 적용합니다.
- `club-theme-keys.txt`는 프론트의 개별 JSON으로부터 `npm run themes:sync`가 생성합니다. 테마 추가/중단 시 두 저장소의 생성물을 함께 배포하고 백엔드를 재시작합니다. `../semo-front-service/SEMO_THEME_GUIDE.md`에 관리 방법이 있습니다.
- 테마 HTTP 검증: 폐기 가능한 `journeyServer` 실행 후 `node scripts/verify-club-appearance.mjs`. 원격 DB에는 테스트 모임/테마를 작성하지 않습니다.
- 모임 검색 `GET /api/semo/v1/clubs/discover`는 각 결과의 `themeKey`를 함께 반환합니다. 공개·활성·미가입 필터와 정렬을 유지하고 표시할 모임의 외관을 한 번에 조회합니다. 설정 행이 없으면 `base-semo`이며 멤버 전용 `/appearance` 권한과 revision은 공개하지 않습니다. 검색 테마 반영에는 백엔드 재시작/배포가 필요하지만 추가 DDL은 없습니다.
- 현재 시작·검색 경로인 GET `/clubs/my`, `/clubs/{clubId}`, `/discovery/clubs`, `/discovery/clubs/{clubId}`에도 `themeKey`를 반환합니다(모두 `/api/semo/v1` 아래, 로그인 필수). 내 모임/검색은 외관을 목록 단위로 일괄 조회합니다. `/profile/join-requests`는 기존 페이지 쿼리에 외관을 연결하며 비공개/비활성 모임의 테마는 null입니다. 저장 후 전파·기본값·권한·revision 충돌 검증은 폐기 가능한 `journeyServer`에서 `node scripts/verify-club-theme-projection.mjs`로 실행합니다. 기존 테이블을 사용하므로 추가 DDL은 없습니다.
- 모임 생성 POST `/api/semo/v1/clubs`의 선택 항목 `themeKey`는 기존 `club_appearance`에 생성 트랜잭션으로 함께 저장합니다. 생략/null은 세모동 블루, 알 수 없는/선택 중단된 키는 400입니다. 응답 `appearance: { themeKey, revision }`는 생성 직후 화면과 후속 변경 버전의 기준입니다. 별도 추가 DDL은 없으며 API 변경 반영에는 백엔드 재시작/배포가 필요합니다.

- 신규 외부 HTTP 호출은 현재 코드처럼 `RestClient` 패턴을 우선합니다.
- DTO는 Java `record` 친화적으로 설계돼 있습니다.
- 리스트 변환은 `stream().toList()` 스타일이 이미 많이 쓰이고 있습니다.
- 기능 추가 시 `feature_catalog -> feature_activation -> feature_permission_catalog -> feature 전용 API/테이블/화면` 흐름을 같이 맞추는 편이 현재 구조와 가장 잘 맞습니다.

## First Use / Execution Progress (2026-09-05)

- `GET/PUT /api/semo/v1/clubs/{clubId}/admin/setup`: 관리자 전용 준비 상태와 기존 카탈로그 기반 시작 구성. 기존 기능 설정과 같은 모임 행 잠금 아래 활성 기능을 병합합니다.
- `DecisionRecordResponse.followUpSummary`: 확정 본문을 변경하지 않고 현재 연결 업무의 전체·완료·지연을 집계합니다. 모임 경계·삭제·기능 비활성·중복 연결을 처리합니다.
- 업무 운영 조회의 `includeScheduleEventId` / `includeDecisionRecordId`는 원본 화면의 선택을 최근 목록 한도 밖에서도 복구합니다. 같은 모임의 연결 가능한 기록만 포함하고 기본 목록은 유지합니다.
- 테이블·DDL 변경은 없습니다. 기존 운영 기록과 연결 필드를 사용합니다.
- 전체 테스트 265개 통과. 로컬 HTTP 여정: `./gradlew :semo-back-service:journeyServer` 후 서비스 디렉터리에서 `node scripts/verify-user-journey.mjs`.
- 테스트 서버는 loopback 30280의 폐기 가능한 H2이며 `src/test`에만 있습니다. 스크립트는 fixture 식별 API를 확인한 뒤에만 데이터를 작성합니다.
- 제품 흐름과 검증 한계: `../semo-front-service/SEMO_COMMERCIAL_READINESS.md`.

교대·당번(`SHIFT_DUTY`, `duties`)은 `DUTY_VIEW`/`DUTY_MANAGE`로 운영 조회·승인을 위임합니다. `src/main/resources/db/ddl/semo_duties_apply.sql`과 `src/main/resources/db/seed/semo_duties_seed.sql`로 새 테이블 5개·기능 1개·권한 2개를 추가하며 초기 OFF와 기존 권한을 보존합니다. 확정 담당은 대체 동의·운영 승인이 끝날 때까지 유지하며, 같은 모임의 교대 간 중복 승인도 클럽 행 잠금으로 직렬화합니다. 현재 검증 기록은 프론트 확장 계획을 따릅니다.

카풀(`CARPOOL`, `carpool`)은 `CARPOOL_VIEW`/`CARPOOL_MANAGE`로 운영 조회·반려·취소를 위임합니다. 승차 승인은 해당 운전자만 수행합니다. `semo_carpool_apply.sql`과 `semo_carpool_seed.sql`로 4개 테이블·기능 1개·권한 2개를 추가하고 초기 OFF·기존 위임을 보존합니다. 상세 집결 정보는 별도 참가자 권한 검사로 반환합니다. 현재 검증 기록은 [SEMO_MORE_EXPANSION_PLAN.md](../semo-front-service/SEMO_MORE_EXPANSION_PLAN.md)를 따릅니다.

멘토링(`MENTORING`, `mentoring`)은 `MENTORING_VIEW`/`MENTORING_MANAGE`로 운영 조회·제안·관계 정리를 위임합니다. 수락은 각 당사자가 직접 처리합니다. `semo_mentoring_apply.sql`과 `semo_mentoring_seed.sql`로 5개 테이블·기능 1개·권한 2개를 추가하며 기존 활성화·위임·기록을 보존합니다. 현재 구현·검증 상태는 [SEMO_MORE_EXPANSION_PLAN.md](../semo-front-service/SEMO_MORE_EXPANSION_PLAN.md)를 따릅니다.

회원 혜택(`MEMBERSHIP_BENEFIT`, `benefits`)은 `BENEFIT_VIEW`/`BENEFIT_MANAGE`로 발급·사용 이력 조회와 운영 처리를 위임합니다. `semo_benefits_apply.sql`·`semo_benefits_seed.sql`로 4개 테이블·기능 1개·권한 2개를 추가하며 초기 비활성, 기존 위임·원장 보존을 유지합니다. 수량·회원별 한도와 사용 정정은 잠금·변경 번호·UUID 불변 이력으로 검증합니다. 현재 검증 상태는 [SEMO_MORE_EXPANSION_PLAN.md](../semo-front-service/SEMO_MORE_EXPANSION_PLAN.md)를 따릅니다.

후원·협력(`SPONSORSHIP`, `sponsorships`)은 `SPONSORSHIP_VIEW`/`SPONSORSHIP_MANAGE`로 운영 조회와 조건·제공 항목·증빙 검토를 위임합니다. `semo_sponsorships_apply.sql`·`semo_sponsorships_seed.sql`로 4개 테이블·기능 1개·권한 2개를 추가하며 초기 비활성, 기존 활성화·위임·원장 보존을 유지합니다. 같은 분야의 배타 기간, 최신 증빙 지정, 현재 담당자의 조회·재시도 권한을 모임 잠금 안에서 검증합니다. 현재 검증 상태는 [SEMO_MORE_EXPANSION_PLAN.md](../semo-front-service/SEMO_MORE_EXPANSION_PLAN.md)를 따릅니다.

봉사시간 확인(`VOLUNTEER_HOURS`, `volunteer-hours`)은 `VOLUNTEER_VIEW`/`VOLUNTEER_MANAGE`로 시간·증빙 조회와 다른 회원의 검토를 위임합니다. `semo_volunteer_hours_apply.sql`·`semo_volunteer_hours_seed.sql`로 3개 테이블·기능 1개·권한 2개를 추가하며 초기 비활성, 기존 활성화·위임·원장 보존을 유지합니다. 자기 인정 금지·전체 구간 중복·최신 제출 참조·인정 취소의 분 단위 증감 이력을 모임 잠금 안에서 검증합니다. 현재 검증 상태는 [SEMO_MORE_EXPANSION_PLAN.md](../semo-front-service/SEMO_MORE_EXPANSION_PLAN.md)를 따릅니다.

사물함 배정(`LOCKER_ALLOCATION`, `lockers`)은 `LOCKER_VIEW`/`LOCKER_MANAGE`로 조회·관리를 위임합니다. `semo_lockers_apply.sql`·`semo_lockers_seed.sql`은 4개 테이블·기능 1개·권한 2개를 추가하며 초기 비활성입니다. 대기 순서·회원당 한 건·사물함당 한 명의 점유와 갱신 공정성, 명시적 비움 확인을 모임 잠금 안에서 검증합니다. 현재 검증 상태는 [SEMO_MORE_EXPANSION_PLAN.md](../semo-front-service/SEMO_MORE_EXPANSION_PLAN.md)를 따릅니다.

활동 자격·수료(`ACTIVITY_QUALIFICATION`, `qualifications`)는 `QUALIFICATION_VIEW`/`QUALIFICATION_MANAGE`로 운영 조회·심사를 위임합니다. `semo_qualifications_apply.sql`·`semo_qualifications_seed.sql`은 5개 테이블·기능 1개·권한 2개를 추가하며 초기 비활성입니다. 불변 기준·증빙·승인 원장과 현재 인정의 대체·취소 관계를 모임 잠금 안에서 검증합니다. 본인 신청은 다른 담당자가 심사하며, 법정 자격 발급이나 서비스 권한 부여와 연동하지 않습니다. 현재 검증 상태는 프론트 [SEMO_MORE_EXPANSION_PLAN.md](../semo-front-service/SEMO_MORE_EXPANSION_PLAN.md)를 따릅니다.

### 가입 안내와 기본 정보 편집 (2026-09-09)

- 현재 체크아웃의 인증된 사용자 GET `/api/semo/v1/clubs/{clubId}/join-preview`는 공개·활성 모임의 탐색용 정보와 요청자 본인의 가입 상태만 반환하며 비공개·비활성 모임은 404입니다. 이 제한은 확인된 코드 동작이며, 비공개 모임도 초대코드로 가입할 수 있다는 [제품 정책과의 정합성 확인](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md#membership-entry-policy)이 필요합니다. 가입·취소는 기존 `/join-requests` 계약을 사용합니다.
- 관리자 PATCH `/api/semo/v1/clubs/{clubId}/admin/settings`: 선택적 `name`(1~120자), `description`(최대 2000자)을 지원합니다. 생략 시 현재 값을 유지하고 빈 소개는 삭제합니다. 지역을 생략한 이름 변경으로 기존 활동 지역이 초기화되지 않습니다.
- 준비 상태의 멤버 단계는 `/admin/members`의 모집 화면으로 연결합니다. 기존 테이블을 사용하며 이번 변경에 DDL은 없습니다.
- 물품 대여 목록의 각 물품은 요청자 본인의 `hasActiveRequest`를 제공합니다. `REQUESTED`·`APPROVED`·`BORROWED`를 신청 내역 페이지와 별도로 조회하며, 물품 자체의 대여 가능 상태인 `available`과 구분합니다. 취소·반려·반납한 신청은 중복 신청 표시에서 제외합니다.


### 계정의 시작 화면·개인 공간 API

아래 경로는 모두 인증이 필요합니다. 게이트웨이의 `/api/semo/**` 인증 정책을 따르며 비로그인 모임 검색 예외는 없습니다.

- `GET /api/semo/v1/discovery/clubs?query=&page=0`, `GET /api/semo/v1/discovery/clubs/{clubId}`: 공개·활성 모임의 최소 소개와 12개 단위 검색 페이지.
- `GET /api/semo/v1/profile/space`: 본인 프로필과 실제 가입·확인 출석·승인 봉사시간·인정 기록에서 계산한 도전과제.
- `GET /api/semo/v1/profile/activity?page=0`: 본인의 가입·출석·봉사/자격 인정과 활동 로그 통합 피드.
- `GET /api/semo/v1/profile/recognitions?page=0`: 승인 당시 제목을 보존하는 본인 자격·수료 이력.
- `GET /api/semo/v1/profile/join-requests?page=0`: 검색 추천 제한과 분리한 본인 가입 대기 목록.
- `PUT /api/semo/v1/profile`: 본인 개인 이름(1~100자)·한 줄 소개(255자 이내) 수정.

계정 식별자는 `UserContext`에서 가져옵니다. 개인 피드는 20개 페이지이며 모든 원장은 `club_member.profile_id` 소유권을 확인합니다. 개인 응답은 HTTP 캐시를 허용하지 않습니다. 활동/인정 피드는 읽기 트랜잭션입니다. 개인 개요와 전시·소개 조회는 누락 획득을 보완하므로 pub master의 쓰기 트랜잭션을 사용합니다. 트로피 전시/다음 목표와 가입 신청별 공개 선택에는 별도 설정 테이블을 사용합니다. 이전 모임의 본인 기록은 조회할 수 있지만 현재 접근 권한을 부여하지 않습니다. 원장 정정 시 미달성 진행률과 현재 통계만 갱신하며 획득한 보상은 영구 유지합니다. 기준·UI 계약은 프론트의 [SEMO_MORE_FEATURE_GUIDE.md](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)에 있습니다.


### 트로피 전시와 가입 심사 활동 소개

개인 도전은 13개 분야·64개입니다. `PersonalAchievementCatalog`가 기존 24개를 포함한 달성 기준을 관리하고 `PersonalAchievementService`가 가입·출석·꾸준함·봉사·자격·업무·멘토링·당번·카풀·물품 반납·대회·투표·분실물 인계를 같은 계정 소유권 기준으로 집계합니다. 진행률은 계정별 그룹 집계 14개와 활성 모임 수 조회 1개를 사용합니다. `personal_achievement`의 불변 획득 기록은 모임 탈퇴·원장 취소·카탈로그 변경에도 유지하며, 상세 기준과 공개 범위는 프론트 [SEMO_MORE_FEATURE_GUIDE.md](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)를 따릅니다.

`PersonalShowcaseService`는 GET/PUT `/profile/showcase`의 대표 성취 3개·다음 목표를 저장합니다. 가입 신청 POST의 선택 필드 `showcase`는 신청별 공개 선택을 같은 트랜잭션으로 저장하며 이전 신청의 공개 선택을 승계하지 않습니다. 운영자 GET `/clubs/{clubId}/admin/more/join-requests/{requestId}/showcase`는 같은 모임의 대기 신청만 허용하고 일반 회원·다른 모임·종료 신청을 차단합니다. 전체 개인 프로필·활동 원장의 임의 계정 조회는 제공하지 않습니다. 본인이 별도로 공개한 대표 뱃지 조회는 아래 별도 계약을 따릅니다.

본인은 GET/PUT `/clubs/{clubId}/join-requests/me/showcase`에서 공개 내용을 확인·변경·철회합니다. 다른 모임 이름/ID·계정 식별자·활동 본문·증빙은 공유 응답에 없으며, 선택한 보유 성취의 획득 당시 기준·기록일과 동의한 현재 합계만 반환합니다. 모든 공개 응답은 `Cache-Control: no-store`입니다.

설정은 `personal_showcase`, `club_join_request_showcase`에, 획득은 `personal_achievement`에 저장합니다. 기존 DB에는 `src/main/resources/db/ddl/semo_personal_showcase_apply.sql`과 `semo_personal_achievements_apply.sql`을 적용합니다. 기본 비공개 선택은 유지합니다. 활동 쓰기와 획득은 같은 트랜잭션이며, 100계정씩 60초 간격의 재확인 작업이 시간 조건과 기존 데이터의 현재 달성 조건을 보완합니다. 최초 과거 달성일을 추정하지 않고 처음 확인한 날짜를 저장합니다. 기준과 모바일 UI 계약은 프론트 [SEMO_MORE_FEATURE_GUIDE.md](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)를 따릅니다.

모임 활동의 업적 기록은 서비스 본문 실행 전부터 모임 → 계정 순서로 잠급니다. 회원 상태 변경과 탈퇴도 같은 순서를 사용하며, 업적의 변경 전·후 기록은 원본 활동과 함께 커밋하거나 롤백합니다. `ClubTransactionBoundaryTest`는 실제 H2 행 잠금으로 회원 상태 변경·탈퇴 경합과 연결 4개에서의 More 동시 요청 4개, 기능별 SQL 실패 격리를 검증합니다.

회귀 검사: `./gradlew :semo-back-service:test --tests '*PersonalSpaceServiceTest' --tests '*PersonalShowcaseServiceTest' --tests '*ClubJoinRequestServiceTest'`. H2 검증과 실제 MySQL 반영/실행 결과는 구분합니다.

2026-09-10 개발 연결 `kimd0.iptime.org:23306 / SEMO`에 위 2개 설정 테이블을 추가했습니다(121→123개). 2개 외래 키, 빈 기본 상태, 해당 생성문의 재실행, 새로운 집계 SQL 2개의 실제 MySQL 실행을 확인했습니다. 백업·실행 범위는 저장소 밖 `/Users/harry/Documents/Codex/2026-09-10/semo-trophies/db-verification.json`에 있습니다. 애플리케이션 재시작·배포는 별도입니다.


종료 임기 지표 보존: 기존 DB에 `src/main/resources/db/ddl/semo_term_metrics_snapshot_apply.sql`을 먼저 적용합니다. 새 종료는 종료 시점에 보존하고, 이전 종료 임기는 남아 있는 기록으로 한 번 이관해 출처를 구분합니다. 세부 조회·마감·트로피 전시 계약은 `../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md`를 따릅니다.

### 개인 트로피·뱃지 획득 확인

- `GET /api/semo/v1/profile/badges/unseen`: 본인 미확인 획득 20개와 총 개수. 활동 집계 없이 영구 원장 조회.
- `PUT /api/semo/v1/profile/badges/seen`: `{badgeIds:[...]}`로 실제 본인 보유 ID 1~20개 확인. 별도 `personal_badge_receipt`에 저장하며 획득 원장은 불변.
- 기존 DB 배포 전 `src/main/resources/db/ddl/semo_personal_badge_receipts_apply.sql` 적용. 신규 테이블 생성 때만 과거 획득을 확인 처리하며 재실행으로 새로운 성취를 숨기지 않습니다.

### 프로필 대표 뱃지

`PersonalProfileBadgeService`는 `personal_profile_badge`에 보유 뱃지 최대 3개와 순서를 저장합니다. GET/PUT `/api/semo/v1/profile/badges/featured`는 인증된 본인 전용이며, POST `/api/semo/v1/profile/badges/lookup`은 로그인한 회원에게 명시적으로 공개한 뱃지의 ID·제목·분야·단계만 묶어서 반환합니다. 요청 대상은 계정/모임 프로필/모임 회원 ID 공간을 구분합니다. 공개 선택을 지워도 영구 획득, 수령 확인, 대표 트로피와 가입 신청의 별도 소개 설정은 유지합니다.

기존 DB에는 `src/main/resources/db/ddl/semo_profile_badges_apply.sql`을 먼저 적용하고 새 백엔드를 실행합니다. 계정 슬롯/보유 ID 중복 방지와 획득 원장 외래키를 사용하며 기존 개인 전시를 공개 선택으로 백필하지 않습니다. 프론트의 [SEMO_MORE_FEATURE_GUIDE.md](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)가 공개 범위·화면·캐시·배포 계약의 단일 기준입니다.

검증: `./gradlew :semo-back-service:test`와 폐기 가능한 H2 `journeyServer`의 `node scripts/verify-profile-badges.mjs`. 테스트 fixture는 `src/test`에만 있으며 loopback의 메모리 H2임을 확인한 뒤에만 예시 획득을 준비합니다.

## 모임 소개와 참여 안내

`POST /api/semo/v1/clubs`, `PATCH /api/semo/v1/clubs/{clubId}/admin/settings`에 독립 `summary`와 선택 `participationInfo`를 지원합니다. 운영자는 공개·가입 방식을 변경할 수 있으며 대기 신청이 있으면 바로 가입 전환을 거절합니다. 생성·조회·검색·가입 미리보기 응답과 권한·초안 계약은 프론트 [기능 가이드](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)의 모임 정보 수정 항목을 따릅니다.

기존 DB는 `src/main/resources/db/ddl/semo_club_information_apply.sql`의 nullable 컬럼 3개를 먼저 적용합니다. 사전 스키마 비교·백업·격리 복원과 SQL 검증 후 1회만 실행하며, 기존 소개·가입·활동 데이터의 백필은 없습니다. 애플리케이션 롤백 시에도 안내 컬럼과 데이터를 유지합니다. 2026-09-11 연결 SEMO 스키마에 컬럼 3개를 적용했습니다. 전체 127개 테이블·834건의 백업과 별도 MySQL 복원 검증을 먼저 수행하고, 적용 후 기존 모든 컬럼 값의 해시가 동일함을 확인했습니다. 이미 적용된 DB에는 SQL을 재실행하지 않습니다. 백업은 `~/Documents/Codex/backups/semo/20260911-084047-club-information/SEMO-before.sql`에 보관하며 실행 중인 개발 서버는 재시작하지 않았습니다.

비공개 전환 후에도 기존 신청자는 본인 PENDING 가입 신청을 취소할 수 있습니다. 취소와 심사는 같은 신청 행 잠금을 사용해 승인이 취소 상태로 덮이지 않으며, 취소 후 신청별 트로피·활동 소개 조회는 차단됩니다. 시작 화면 대기 목록의 취소와 관련 캐시 갱신 계약은 프론트 기능 가이드를 따릅니다.

검증은 루트의 `./gradlew :semo-back-service:test --tests 'semo.back.service.feature.club.*' --tests 'semo.back.service.feature.clubfeature.*'`와, 폐기 가능한 `journeyServer` 실행 후 이 디렉터리의 `node scripts/verify-club-information.mjs`를 사용합니다. HTTP 스크립트는 127.0.0.1:30280의 H2 표식을 확인한 뒤 테스트 데이터를 작성하며 실제 사용자 데이터와 운영 OAuth를 대신하지 않습니다.


### Account and membership settings (2026-09-11)

- `GET/PUT /api/semo/v1/profile/notification-settings?clubId=...`: omit clubId for the account setting. Per-club writes require active membership. The publisher applies account and club preferences before inserting notifications; existing inbox entries remain.
- `GET/POST /api/semo/v1/clubs/{clubId}/membership/withdrawal`: inspect departure options and withdraw with explicit confirmation. Owners must choose an active successor or close a club with no other current members. Closing also cancels pending join requests.
- `GET/POST /api/semo/v1/profile/withdrawal`: inspect owned clubs and disconnect the 세모동 profile. The shared authentication account is retained. Shared records and immutable awards keep their foreign keys; personal identity/settings and public badge selection are cleared. Re-entry creates a new service profile. No shared-auth deletion endpoint is called.
- `PUT /api/semo/v1/clubs/{clubId}/profile` accepts optional `tagline` (255 characters); omission preserves it and an empty string clears it.
- DDL: `semo_ddl_all.sql` includes `profile_notification_preference`; existing schemas use `semo_notification_preferences_apply.sql`. Applied to development 세모동 on 2026-09-11.
- Validation: `AccountSettingsIntegrationTest` and `node scripts/verify-account-settings.mjs` against `journeyServer` cover scope/authorization, persistence, departure, rejoin, ownership transfer and anonymization.
- Destructive Hibernate DDL is now refused for persistent databases by `SchemaGenerationGuard`. `JourneyTestServer` explicitly selects test and rejects non-memory URLs/drivers before creating database beans. Safety tests cover MySQL, a persistent replica, a file database and a wrong driver.

### 공개 모임 검색 조건

`GET /api/semo/v1/discovery/clubs`는 `query`, `page`와 선택 필터 `category`, `tag`, `regionScope`, `province`, `district`, `membership`, `affiliation`, `sort=LATEST|NAME`을 받습니다. 12개 단위 DB 페이징과 전체 개수, 한국어 분류·활동 표시명/복수 단어 검색을 지원합니다. 로그인 필수·공개 및 활성 모임 한정 정책을 유지합니다. 기존 컬럼을 사용하며 DDL 변경은 없습니다. 프론트보다 먼저 백엔드를 재시작/배포합니다.

회귀 검증: `./gradlew :semo-back-service:test --tests '*PublicClubDiscoverySearchTest' --tests '*ClubJoinRequestServiceTest' --tests '*ClubRegion*'`. HTTP 검증은 별도 `journeyServer`에서 `node semo-back-service/scripts/verify-club-discovery.mjs`를 실행합니다. UI 및 운영 검증 경계는 `../semo-front-service/SEMO_DISCOVERY_REVIEW.md`를 따릅니다.

### 기본 프로필 활동지역

`profile_user.activity_region_scope`, `activity_region_depth1_code`, `activity_region_depth2_code`는 nullable이며 자동 생성 프로필에는 모두 null입니다. `PUT /api/semo/v1/profile/activity-region`으로 본인 지역을 저장/해제하고 기존 summary/initialize/space 응답에서 조회합니다. 공통 지역 카탈로그로 검증하며 이름 수정/재로그인은 지역을 보존합니다. 기존 DB에는 `src/main/resources/db/ddl/semo_profile_activity_region_apply.sql`의 누락 컬럼만 먼저 적용해야 합니다. 2026-09-11 개발 DB(`kimd0.iptime.org:23306/SEMO`)에 세 nullable 컬럼을 `ALGORITHM=INSTANT`로 적용했습니다. 프로필 테이블 백업과 별도 로컬 MySQL 복원/변경 검증 후 실행했고, 기존 19건의 모든 원본 컬럼 해시가 적용 전후 일치하며 활동지역은 모두 미설정(NULL)입니다. 백업·검증 기록은 `/Users/harry/.codex/backups/semo-profile-region-20260911-171551/verification.json`에 보관합니다. 다른 환경은 현재 컬럼 상태를 먼저 확인하며 이미 적용된 DB에는 SQL을 재실행하지 않습니다. 이 적용 작업에서 기존 백엔드 프로세스는 재시작하지 않았습니다.

검증: 루트에서 `./gradlew :semo-back-service:test --tests '*ProfileActivityRegionTest' --tests '*ProfileUserServiceTest' --tests '*ProfileControllerTest' --tests '*PersonalSpaceServiceTest' --tests '*PublicClubDiscoverySearchTest'`. `journeyServer`를 실행한 뒤 `node semo-back-service/scripts/verify-profile-region.mjs`로 격리 HTTP 검증을 실행합니다.


### 직책 기록·기기 푸시 확장 (2026-09-14)

직책·활동 `/clubs/{clubId}/more/roles`는 현재 직책의 활동과 원본 업무를 이어받는 화면입니다. 별도 인수 확인 없이 배정 직후 이전 담당자의 활동을 읽고 미완료 직책 업무를 처리합니다. `ClubActivityAspect`/`PositionActivityRecorder`가 성공한 담당 기능 행동을 같은 트랜잭션에 저장하며 당시 이름과 직책명을 보존합니다. 업무·협업·첨부·개인 시작 화면은 현재 직책 배정을 따릅니다. 제품 계약은 `semo-front-service/SEMO_MORE_FEATURE_GUIDE.md`의 직책 활동 절이 단일 기준입니다.

- 기존 스키마: `semo_continuity_apply.sql`의 과거 메모 보존 기반에 더해 `src/main/resources/db/ddl/semo_position_workspace_apply.sql`을 적용합니다. 2026-09-14 실제 SEMO DB 구조 확인·백업 후 컬럼 3개와 `club_position_activity`를 추가했고 인덱스/외래 키를 재조회했습니다. 기존 업무 21건·직책 배정 이력 4건은 보존했습니다. 기존 개인 업무나 과거 활동을 임의로 직책에 연결하지 않습니다.
- ROLE_MANAGEMENT 메뉴 범위는 USER_AND_ADMIN, HANDOVER는 ADMIN_ONLY입니다. 별도 인수인계 더보기 카드 대신 운영 직책 관리의 참고자료에서 과거 메모를 제공합니다. 메모 `revision`·확인 이력과 발행 문서 연결은 호환 목적으로 유지합니다. 새 백엔드·프론트를 함께 배포/재시작해야 합니다.
- 신규 전체 스키마: `semo_ddl_all.sql`, 카탈로그: `semo_seed_all.sql`에 반영되어 있습니다.
- 푸시: `SEMO_PUSH_PUBLIC_KEY`, `SEMO_PUSH_PRIVATE_KEY`, `SEMO_PUSH_SUBJECT` (VAPID 연락처)를 백엔드 비밀 설정에 넣습니다. 개인 키는 프론트나 저장소에 넣지 않습니다. 세 값이 없으면 워커가 비활성화됩니다. 초기 지연 60초, 조회 간격 30초이며 기기별 실패는 15분 후 재시도합니다. 계정/모임 수신 설정과 기기별 조용한 시간을 적용하며 기존 알림 중 최근 24시간의 미열람 소식을 전달합니다.
- 푸시 연결 최대 10기기, 허용된 브라우저 푸시 제공자 HTTPS 주소만 연결하며 리다이렉트를 따르지 않습니다. 웹 푸시는 기기/브라우저 지원과 HTTPS가 필요합니다. 이 구현의 발송 검증은 모의 전송이며 실제 공급자/실기기 수신은 미검증입니다.
- 검증: `./gradlew :semo-back-service:test`, 격리된 `:semo-back-service:journeyServer`에서 `node semo-back-service/scripts/verify-position-workspace.mjs` 및 기존 `verify-continuity.mjs`. 스크립트는 `__journey-fixture` 표식이 없는 서버에 쓰기를 하지 않습니다.

### 더보기 사용자·운영 조회 분리 (2026-09-14)

사용자 조회는 운영 권한을 가진 계정도 공개 자료·자기 신청 범위로 제한합니다. 전체 운영 조회와 관리 액션 표시는 `/admin/more` 경로에서 해당 기능 권한을 확인합니다. 기존 공용 변경 경로는 기능 권한·본인 관계·상태 검증을 유지합니다.

- `GET .../more/roles`: 현재 맡은 활성 직책만, 업무 등록 없이 조회
- `GET .../admin/more/roles/activity`: OWNER/ADMIN의 전체 직책 활동 조회
- `POST .../admin/more/roles/{positionId}/todos`: 직책 업무 등록 (기존 사용자 경로에서 이동)
- 분리 HTTP 검증: 메모리 H2 `journeyServer`에 `node scripts/verify-more-mode-boundary.mjs` 실행. 실제 DB에는 실행하지 않습니다.

추가 DDL은 없습니다. 사용자·운영자 경로 계약이 함께 바뀌므로 프론트와 백엔드를 함께 반영합니다. 제품 상세는 프론트 기능 가이드의 사용자·운영자 더보기 분리 절을 따릅니다.

### 직책의 이전 사례에서 업무 수행까지 (2026-09-14)

직책별 완료 업무 커서 목록과 정확한 업무 상세를 제공합니다. 후임자는 기존 협업 API의 체크리스트·댓글·첨부를 참고하고 현재 업무를 처리합니다. 기존 업무 생성 API의 `responsiblePositionId`는 반복·기한·관련 근거 설정과 함께 사용하며 개인 배정과 혼합하지 않습니다. 현재 담당 관계·모임·기능 권한은 각 요청에서 확인합니다.

문서·결정 명령과 직책 업무의 성공 활동에 원본 종류·ID를 저장합니다. 문서 발행은 발행 버전까지 고정하며, `PositionActivitySourceResolver`가 사용자/운영 모드와 현재 공개 범위를 확인한 뒤 링크를 제공합니다. 과거 연결이 없는 활동은 설명만 유지합니다.

- 스키마: `src/main/resources/db/ddl/semo_position_activity_sources_apply.sql`. `information_schema.columns`를 확인해 누락 컬럼만 적용합니다. 2026-09-14 실제 세모동의 `club_position_activity`에 nullable `resource_type`·`resource_id`·`resource_version` 3개를 추가하고 형식/nullable을 재조회했습니다. 적용 전후 활동 행 수는 0건으로 동일하며 기존 테이블/레코드 재생성은 없습니다. 새 코드는 백엔드·프론트 재시작/배포 후 사용합니다.
- 검증: 백엔드 전체 2,201개 통과. `PositionWorkspaceIntegrationTest`는 후임자의 이전 업무 조회·권한 회수·30개 초과 미완료 업무·일반 작성기 직책 배정·발행 후 개정한 문서의 당시 버전 연결을 포함합니다. H2 HTTP 직책 흐름 27개와 더보기 모드 분리 78개를 확인했습니다.

### 사용 모드 기록

모임 API의 `X-Semo-Usage-Mode`는 USER/ADMIN 사용 의도이며 서버의 기존 권한 검증을 유지합니다. 공지·일정·투표·대회 작성 모드와 활동·도구별 처리 이력을 별도로 보존합니다. 기존 DB에는 `src/main/resources/db/ddl/semo_usage_mode_apply.sql`의 누락 컬럼만 추가해야 합니다. dev 세모동에는 2026-09-14 적용했습니다. 전체 계약은 프론트 [SEMO_MORE_FEATURE_GUIDE.md](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)의 사용자·운영자 사용 구분을 따릅니다.

### 반복 업무 자동 생성

업무 생성/수정의 `recurrenceMode`는 기존 완료 후 생성 `AFTER_COMPLETION`과 날짜 기준 `CALENDAR`를 구분합니다. 날짜 기준은 시작일(없으면 마감일)의 한국 날짜에 생성하며 이전 미완료 회차도 보존합니다. `ClubTodoCalendarWorker`는 기본 60초마다 처리하고, `semo.todo.recurrence.initial-delay-ms`/`poll-ms`로 기동 지연과 간격을 조정합니다. 테스트 프로필에서는 자동 스케줄러를 실행하지 않고 서비스를 직접 검증합니다. 최근 회차의 반복 중단은 `PUT /api/semo/v1/clubs/{clubId}/admin/more/todos/{todoItemId}/recurrence/stop`입니다.

기존 DB는 `src/main/resources/db/ddl/semo_todo_recurrence_mode_apply.sql`의 누락 컬럼·인덱스를 적용한 뒤 재시작합니다. 전체 DDL은 기존 DB에 실행하지 않습니다. 회차 생성·수정·중단과 UI 기준은 프론트 [SEMO_MORE_FEATURE_GUIDE.md](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)의 반복 업무 생성 방식 절을 따릅니다.

일정 정원·선착순 대기: 참석 요청은 일정 행 잠금 안에서 `GOING` 또는 `WAITLISTED`로 결정하며 취소·정원 확대 시 기존 대기자부터 자동 확정합니다. 상세·목록 응답의 `waitingCount`, `myWaitlistPosition`, `participationOpen`이 화면 기준입니다. 기존 DB에는 `src/main/resources/db/ddl/semo_schedule_waitlist_apply.sql` 적용 후 재시작이 필요합니다. 승급 앱 알림은 같은 트랜잭션에 저장하고 기존 Web Push 전달 경로를 사용합니다. VAPID·기기 등록·수신 설정·조용한 시간을 따릅니다. 제품 기준과 예외는 프론트 [SEMO_MORE_FEATURE_GUIDE.md](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)의 일정 정원·선착순 대기 계약을 확인합니다.

### 모임 회칙 (CLUB_RULES)

모임의 회원 자격·회비·임원과 임기·운영 수칙을 제정하고 개정 이력을 보존합니다. 사용자 More에서는 현재·시행 예정·이전 회칙 열람과 본인 확인, 운영자 More에서는 초안·발행·시행 예고 취소·적용 종료·회원 확인 현황을 제공합니다. 발행본은 게시판과 시행일의 캘린더에 연결됩니다. 기능 활성화와 `RULE_VIEW`/`RULE_MANAGE` 직책 권한은 기존 기능 설정을 사용합니다.

- 화면: `/clubs/{clubId}/more/rules`, `/clubs/{clubId}/admin/more/rules`
- API: `/api/semo/v1/clubs/{clubId}/more/rules`, `/api/semo/v1/clubs/{clubId}/admin/more/rules`
- 배포: 백엔드 `src/main/resources/db/ddl/semo_rules_apply.sql` 후 `src/main/resources/db/seed/semo_rules_seed.sql`. 대상 SEMO 스키마에서 실행하며 초기에는 기능이 꺼져 있습니다. 기존 데이터와 권한은 보존합니다.
- 단일 상세 계약: [SEMO_MORE_FEATURE_GUIDE.md](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)의 모임 회칙 계약. 확인은 회칙 열람 기록이며 개정 찬반 투표를 대신하지 않습니다.


### 강의·레슨 안내

`TRAINING_COURSE`는 소개 전용 기능입니다. 제목·소개, 강사 이름·소개·공개 연락처와 선택적인 비용·입금처 안내를 보여주며 회원은 강사에게 직접 문의합니다. 신청·수강생 관리·입금 내역·시간표 기능은 제공하지 않습니다.

운영자는 소개 작성과 강사 배정, 공개·숨김을 관리하고 배정된 강사는 `내 소개 관리`에서 내용을 편집합니다. 공개된 소개만 회원 목록과 게시판에 나타나며 캘린더에는 노출하지 않습니다. 화면/API 경로는 기존 `courses`를 유지합니다.

신규 DB는 `semo_courses_apply.sql`과 `semo_courses_seed.sql`, 기존 DB는 `semo_course_directory_apply.sql`과 최신 seed를 적용합니다. 공개용 연락처는 빈 값으로 추가하며 기존 비공개 연락처·계좌를 노출하지 않습니다. 이전 신청·수강·금전 기록은 DB에서 보존합니다. 상세 기준은 프론트 [SEMO_MORE_FEATURE_GUIDE.md](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)의 강의·레슨 안내 계약입니다.

- 활동 앨범 `feature/album`: `ACTIVITY_ALBUM` 카탈로그와 `ALBUM_VIEW`/`ALBUM_MANAGE` 권한, 회원/운영 API, 사진별 공개 검토·삭제 요청·운영 이력. 기존 DB에는 `semo_albums_apply.sql` 및 `semo_albums_seed.sql`을 적용합니다. 이미지 서버의 보호된 사진 첨부 지원도 함께 배포합니다. 단일 제품 계약은 프론트 [SEMO_MORE_FEATURE_GUIDE.md](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)를 따릅니다.

### 게스트 신청·회원 대신 신청

`GUEST_VISIT` 활성화 → `GUEST_VIEW`/`GUEST_MANAGE` → `feature/guest` API로 연결합니다. 본인 신청과 기존 회원의 앱 사용자·미사용자 게스트 신청은 모두 운영자 승인 대기입니다. 희망 시간 직접 입력/명시적으로 게스트 신청을 허용한 기존 일정 선택을 지원하며 모임 가입·일반 참석 정원과 분리합니다. 운영자의 별도 회차 생성·모집 운영·초대 토큰 발급은 제거했습니다.

DB는 `semo_guests_apply.sql` → `semo_guests_seed.sql` → `semo_guest_requests_apply.sql` → `semo_guest_external_apply.sql` 후 재시작합니다. 기존 회차/초대 행은 역사 기록으로 보존하고 신규 일정 공개는 기본 OFF입니다. 상세 권한·알림·검증 계약은 프론트 [SEMO_MORE_FEATURE_GUIDE.md](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)를 따릅니다.

앱 미사용자는 이름과 선택 연락처로 등록하며, 신청한 회원이 승인 안내를 전달합니다. 운영자 승인이 최종 단계이고 이후 출석·불참 처리는 하지 않습니다.

### 모임 간 교류

`CLUB_EXCHANGE` 기능은 한 주최 모임과 여러 참가 모임의 교류를 연결합니다. 참가 신청은 주최 측 승인, 참여 제안은 상대 측 수락으로 각각 바로 확정됩니다. 사용자 조회와 운영자 처리 API를 분리하며, 확정된 참가 모임은 같은 원본을 게시판·캘린더에서 확인합니다. 신청 메시지와 내부 회원 정보는 모임 간에 공유하지 않습니다. 상세 정책은 `../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md`의 모임 간 교류 계약을 따릅니다.

기존 DB에는 `src/main/resources/db/ddl/semo_exchanges_apply.sql`을 적용한 뒤 `src/main/resources/db/seed/semo_exchanges_seed.sql`을 적용합니다. 기능은 초기 OFF이며 기존 활성화·직책 권한은 변경하지 않습니다. 새 DB의 통합 DDL/seed에도 포함되어 있습니다.

### 모임 고유 번호

- 공유·검색에는 `club_public_number.public_number`의 무작위 16자리 문자열을 사용합니다. 내부 `club_id`와 데이터 참조는 분리합니다.
- 모임 생성 시 같은 트랜잭션에서 발급하며 DB UNIQUE 충돌은 기존 값을 바꾸지 않고 최대 32번 재발급합니다. 공개 범위나 이름 변경·폐쇄로 번호를 재사용하지 않습니다.
- 기존 DB 적용: `src/main/resources/db/ddl/semo_club_public_number_apply.sql`. 백업 후 실행하고 누락·잘못된 번호 집계가 모두 0인지 확인한 뒤 백엔드·프론트를 함께 반영합니다. 새 DB에는 `semo_ddl_all.sql`을 사용합니다.
- 입력은 공백 제거 후 16자리만 허용하고 응답·복사도 문자열입니다. 현재 공개 탐색의 번호 조회 API `/api/semo/v1/discovery/clubs/by-number/{clubNumber}`는 로그인과 공개·활성 조건을 적용합니다. 이 번호와 초대코드의 대응 및 비공개 가입 경로는 [가입 정책의 구현 확인 범위](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md#membership-entry-policy)를 따릅니다.
- 검증: `ClubNumberServiceTest`는 충돌·동시 발급·롤백·앞자리 0·정밀도·공개 범위를, `scripts/verify-club-discovery.mjs`와 `verify-exchanges.mjs`는 폐기 가능한 H2 서버에서 HTTP 흐름을 확인합니다.

## 앱 기능 독립성

기능을 단독으로 사용하고 필요한 때만 다른 기능과 연결하는 기준은 [기능 가이드](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md) 4.0을 따릅니다. 코드 패키지 분리 자체를 이 요구의 목표로 삼지 않습니다.

## 개인 스크랩

인증 계정 전용 `/api/semo/v1/profile/scraps`와 `/folders`에서 기록·장소·링크, 개인 폴더와 메모를 관리합니다. `feature/scrap`에서 소유권·수정 버전·중복 저장을 검증하고 원본 조회 SQL은 `database/pub/repository/ScrapSourceRepository`에서 기존 회원 공개 콘텐츠 정의를 재사용합니다. 다른 기능 활성화는 필수 조건이 아니며, 접근 불가한 원본의 제목·링크는 숨기고 개인 메모를 유지합니다.

기존 DB에는 `src/main/resources/db/ddl/semo_personal_scraps_apply.sql`을 먼저 적용합니다. `personal_scrap_folder`, `personal_scrap`을 추가하며 seed는 없습니다. 전체 DDL도 동기화했으나 기존 DB에 전체 DDL을 실행하지 않습니다. 제품 계약은 `../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md`의 개인 스크랩 절을 따릅니다.

2026-09-21 로컬 설정이 가리키는 `kimd0.iptime.org:23306/SEMO`에 추가 SQL을 적용했습니다. 두 테이블의 컬럼·고유 제약·인덱스·외래키를 확인했으며 기존 데이터 변경이나 서비스 배포는 수행하지 않았습니다. 기능 테스트와 HTTP·브라우저 검증은 폐기 가능한 H2에서 수행했습니다. 다른 DB에는 별도 적용 여부를 확인해야 합니다.

- 집중 검증: 루트에서 `./gradlew :semo-back-service:test --tests '*ScrapServiceTest'`
- HTTP·브라우저: `journeyServer`(30280), 인증 URL 31281을 사용하는 격리 Next(31303)를 준비한 뒤 프론트 `node scripts/verify-personal-scraps.mjs`. Playwright와 Chrome이 필요하며 인증은 스크립트에서 모의 처리합니다.

## 기록 통합 검색

`GET /api/semo/v1/profile/record-search?q=&clubId=&kind=ALL&from=&to=&page=0`에서 인증 계정이 접근할 수 있는 공지·일정·결정·재정 기록을 조회합니다. `feature/recordsearch`에서 입력·한국 날짜의 기간 표현을 해석하고 기존 결정·재정 권한 판정을 재사용합니다. `database/pub/repository/RecordSearchRepository`에서 접근 범위를 적용한 원본 조회·단어 검색·정렬·20개 페이지 처리를 수행합니다. 기존 테이블을 읽기만 하며 추가 DDL이나 seed는 없습니다. 상세 공개 범위·날짜·화면 계약은 프론트 기능 가이드를 따릅니다.

- 집중 검증: `./gradlew :semo-back-service:test --tests '*RecordSearch*Test'`
- HTTP·브라우저: 위와 동일한 격리 서버 구성에서 프론트 `node scripts/verify-record-search.mjs`.

## 설문조사

`SURVEY` 기능의 작성·초안 수정/삭제·배포·응답/수정·마감·결과 집계는 `feature/survey`에서 담당합니다. 일정·행사·투표 없이 단독 활성화할 수 있습니다. 사용자 `/api/semo/v1/clubs/{clubId}/more/surveys`, 운영자 `/api/semo/v1/clubs/{clubId}/admin/more/surveys` 아래에 목록과 `/{surveyId}` 상세를 제공합니다. 응답은 `PUT /{surveyId}/response`, 운영 액션은 `POST /{surveyId}/{publish|close}`, 집계는 `GET /{surveyId}/results`, 서술 응답은 `GET /{surveyId}/questions/{questionId}/answers?page=0`입니다.

- 추가 SQL: `src/main/resources/db/ddl/semo_surveys_apply.sql` 이후 `src/main/resources/db/seed/semo_surveys_seed.sql`. 6개 전용 테이블과 기능·권한 카탈로그를 추가하고 기존 활성화·원장을 유지합니다. 기준 all 파일도 동기화했습니다. 2026-09-21 사용자 요청으로 로컬 설정의 `kimd0.iptime.org:23306/SEMO`(MySQL 8.0.32)에 두 SQL을 적용했습니다. 6개 테이블의 51개 컬럼·20개 명명 제약·11개 외래키와 인덱스를 원본 SQL과 대조했습니다. 기존 기능 활성화 205건과 직책 권한 68건은 적용 전후 건수·체크섬이 동일하며 검증용 설문 데이터는 넣지 않았습니다. 애플리케이션 배포는 별도입니다.
- 조회·집계·페이지 처리는 `database/pub/repository/Survey*Repository`에 둡니다. 게시판 공개 소스에는 배포 안내만 포함하며 기명 답변은 제외합니다. API는 `Cache-Control: no-store`를 반환합니다. 상세 계약은 프론트 기능 가이드의 설문조사 절을 따릅니다.
- 집중 검증: `./gradlew :semo-back-service:test --tests '*Survey*Test'`. H2 기반 생명주기·권한·모임/질문 경계·재전송·수정 충돌·동시 제출/마감·추가 DDL 재실행을 확인합니다. H2 검증은 실제 MySQL 적용을 대신하지 않습니다.
- 실제 HTTP·Chrome: `journeyServer`(30280), 격리 Next(31303, 인증 URL 31281) 실행 후 프론트 `node scripts/verify-surveys.mjs`. 인증만 모의 처리하고 기능 API는 실제 H2 HTTP를 호출합니다. 캡처는 `/tmp/semo-survey-qa`에 보관합니다.

## 회원 Q&A

- 독립 More 기능 `MEMBER_QA`, 기본 OFF. 질문 등록·회원 답변·작성자 채택·직접 해결·추가 질문/재질문을 지원하며 피드백·문서 자료실·일정 활성화가 필요하지 않습니다. 질문/답변/이력은 `qa_question`, `qa_answer`, `qa_event`에서 소유합니다.
- 사용자 API `/api/semo/v1/clubs/{clubId}/more/questions`, 운영 API `/admin/more/questions`에서 목록·`/{questionId}` 상세를 조회합니다. 회원 작성·수정, `/answers`, `/accept`, `/resolve`, `/follow-up`, `/delete` 작업은 작성자와 상태·revision을 검사합니다. 삭제는 요청 UUID를 받는 `POST .../delete`이며 재전송을 중복 처리하지 않습니다.
- `QA_VIEW`는 숨긴 내용을 포함한 운영 조회, `QA_MANAGE`는 `/moderation` 숨김·복원입니다. 운영 권한으로 다른 회원의 답변 채택·해결을 대신하지 않습니다. 운영 사유는 회원 API에서 제외합니다. 질문 잠금으로 답변 변경·채택·재질문을 직렬화하며 채택된 답변은 보존합니다. 순환 FK를 피한 `accepted_answer_id`는 이 잠금 안에서 같은 질문의 실제 답변인지 검사합니다.
- 기존 DB에는 `src/main/resources/db/ddl/semo_qa_apply.sql` 이후 `src/main/resources/db/seed/semo_qa_seed.sql`을 적용합니다. 전체 DDL·seed도 동기화했으며 기존 DB에 전체 DDL을 실행하지 않습니다. 2026-09-21 사용자 요청으로 로컬 설정이 가리키는 `kimd0.iptime.org:23306/SEMO`(MySQL 8.0.32)에 두 SQL을 적용했습니다. 3개 테이블의 40개 컬럼·14개 제약·7개 외래키·3개 조회 인덱스를 대조했고 기존 활성화 205건·직책 권한 68건의 건수와 체크섬이 유지됨을 확인했습니다. 실제 DB에 테스트 기록은 넣지 않았으며 새 기능은 기본 OFF입니다. 애플리케이션 배포는 별도입니다.
- 집중 검증: `./gradlew :semo-back-service:test --tests '*Qa*Test'`. 생명주기·권한·채택 충돌·숨김/복원·재전송·페이지·추가 DDL 재실행을 H2에서 확인합니다.
- 실제 HTTP·Chrome: `journeyServer`(30280), 격리 Next(31303, `NEXT_PUBLIC_SEMO_API_URL=http://127.0.0.1:30280`, `NEXT_PUBLIC_AUTH_API_URL=http://127.0.0.1:31281`, `NEXT_PUBLIC_API_MODE=direct`) 실행 후 프론트 `node scripts/verify-qa.mjs`. 인증만 모의 처리하고 기능 API는 폐기 가능한 H2를 호출합니다. 캡처는 `/tmp/semo-qa-browser`에 두며 기능 계약은 프론트 가이드의 회원 Q&A 절을 따릅니다.

## 무료 추첨

- 독립 More 기능 `FREE_RAFFLE`, 기본 OFF. 회원 혜택·재정·일정 없이 운영자가 경품·응모 조건·당첨 인원을 설정하고 회원의 무료 응모를 받습니다. 응모 시작 후 조건을 고정하며 운영자가 마감·추첨합니다. 전체 회원은 자동 응모되지 않습니다.
- 사용자 API `/api/semo/v1/clubs/{clubId}/more/raffles`, 운영 API `/admin/more/raffles`에서 목록·`/{raffleId}` 상세를 조회합니다. 회원의 `/enter`, `/withdraw`, `/confirm`과 운영자의 `/publish`, `/close`, `/draw`, `/redraw`, `/cancel`, `/delete`는 POST입니다. `RAFFLE_VIEW`는 운영 조회, `RAFFLE_MANAGE`는 운영 변경이며 응모자 전체 명단은 운영 API `/entries`만 제공합니다.
- 추첨 행 잠금 아래 현재 활동 중이고 취소하지 않은 응모자만 `SecureRandom`으로 선정합니다. 부족하면 가능한 인원만 당첨됩니다. 재추첨은 사유를 남겨 현재 당첨자 1명을 교체하고 기존·현재 당첨자를 후보에서 제외합니다. `raffle_campaign`, `raffle_entry`, `raffle_round`, `raffle_selection`, `raffle_event`에 원장·회차·결과·재전송 이력을 보존합니다. 당첨 확인은 경품 지급 완료를 의미하지 않습니다.
- 기존 DB에는 `src/main/resources/db/ddl/semo_raffles_apply.sql` 이후 `src/main/resources/db/seed/semo_raffles_seed.sql`을 적용합니다. 전체 DDL·seed도 동기화했으며 기존 DB에 전체 DDL을 실행하지 않습니다. 2026-09-21 사용자 요청으로 로컬 설정이 가리키는 `kimd0.iptime.org:23306/SEMO`(MySQL 8.0.32)에 두 SQL을 적용했습니다. 5개 테이블의 53개 컬럼·25개 제약·12개 외래키·3개 조회 인덱스를 대조했고 기존 활성화 205건·직책 권한 68건의 건수와 체크섬이 유지됨을 확인했습니다. 실제 DB에 테스트 기록은 넣지 않았으며 새 기능은 기본 OFF입니다. 애플리케이션 배포는 별도입니다.
- 집중 검증: `./gradlew :semo-back-service:test --tests '*Raffle*Test'`. 실제 HTTP·Chrome: `journeyServer`(30280), 격리 Next(31303, `NEXT_PUBLIC_SEMO_API_URL=http://127.0.0.1:30280`, `NEXT_PUBLIC_AUTH_API_URL=http://127.0.0.1:31281`, `NEXT_PUBLIC_API_MODE=direct`)를 실행한 뒤 프론트 `node scripts/verify-raffles.mjs`. 인증만 모의 처리하며 실제 기능 API는 폐기 가능한 H2를 호출합니다. 캡처는 `/tmp/semo-raffle-browser`에 둡니다. 제품 계약은 프론트 기능 가이드의 무료 추첨 절을 따릅니다.

## 돌림판

- 독립 More 기능 `RANDOM_WHEEL`, 기본 OFF입니다. 회원이 제목·설명·후보 2~30개를 저장하고 모든 활동 회원이 같은 확률로 하나를 선택합니다. 장소·일정·무료 추첨 등 다른 기능에 의존하지 않습니다.
- 사용자 API `/api/semo/v1/clubs/{clubId}/more/wheels`, 운영 API `/admin/more/wheels`에 목록·생성, `/{wheelId}` 상세·수정, `/archive`, `/restore`가 있습니다. `/spin`은 사용자 경로에서만 호출합니다. 작성자는 본인 기록을 관리하고 `WHEEL_VIEW`/`WHEEL_MANAGE`는 운영 조회/전체 관리를 구분합니다.
- `wheel_record`, `wheel_event`에서 후보·상태·설정 버전과 당시 후보·결과·행위자·회차를 보존합니다. 서버 `SecureRandom.nextInt`로 같은 확률로 선택하고, 행 잠금·revision·UUID/요청 해시로 동시 수정과 재전송을 처리합니다. 같은 요청은 동일한 결과를 반환하며 설정 수정 후에도 기존 결과 스냅샷을 유지합니다.
- 기존 DB에는 `src/main/resources/db/ddl/semo_wheels_apply.sql` 다음 `src/main/resources/db/seed/semo_wheels_seed.sql`을 적용합니다. 전체 DDL·seed도 동기화했으며 기존 DB에 전체 DDL을 실행하지 않습니다. 2026-09-21 사용자 요청으로 로컬 설정이 가리키는 `kimd0.iptime.org:23306/SEMO`(MySQL 8.0.32)에 두 SQL을 적용했습니다. 2개 테이블의 27개 컬럼·13개 제약·4개 외래키·2개 조회 인덱스를 대조했고 기존 활성화 205건·직책 권한 68건의 건수와 체크섬이 유지됨을 확인했습니다. 실제 DB에 테스트 기록은 넣지 않았으며 새 기능은 기본 OFF입니다. 애플리케이션 배포는 별도입니다.
- 집중 검증: `./gradlew :semo-back-service:test --tests '*Wheel*Test'`. 실제 HTTP·Chrome: 격리 H2 `journeyServer`(30280), 격리 Next(31303, `NEXT_PUBLIC_SEMO_API_URL=http://127.0.0.1:30280`, `NEXT_PUBLIC_AUTH_API_URL=http://127.0.0.1:31281`, `NEXT_PUBLIC_API_MODE=direct`)를 실행한 뒤 프론트 `node scripts/verify-wheels.mjs`. 인증만 모의 처리하며 기능 API는 폐기 가능한 H2를 사용합니다. 캡처는 `/tmp/semo-wheel-browser`에 보관합니다. 제품 계약은 프론트 기능 가이드의 돌림판 절을 따릅니다.

### QR 출석과 투표 마감 알림

기존 출석 관리에서 QR을 발급하고 확정 참석 회원이 본인 출석을 확인합니다. 기존 투표에는 기본 OFF인 미응답자 마감 알림을 설정합니다. 제품·권한·주기·재발송 계약은 [기능 가이드](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)의 QR 현장 출석·투표 미응답 알림을 따릅니다.

기존 DB 배포 전 `src/main/resources/db/ddl/semo_attendance_qr_poll_reminder_apply.sql`로 2개 테이블을 추가합니다. seed 변경은 없습니다. 처리 주기는 `semo.poll.reminder.poll-ms`(기본 30000), 시작 지연은 `semo.poll.reminder.initial-delay-ms`(기본 30000)입니다. `test` 프로필에서는 자동 발송 worker를 실행하지 않습니다.

검증: `./gradlew :semo-back-service:test --tests '*AttendanceQrPollReminderTest'`. 테스트는 폐기 가능한 H2를 사용하며 실제 운영 DB 적용과 실제 기기 푸시 수신을 증명하지 않습니다.

2026-09-21 설정된 SEMO DB에 QR 출석·투표 알림 추가 SQL 적용을 완료했습니다. 2개 테이블·15개 컬럼·외래키 3개·마감 시점 CHECK와 인덱스를 확인했고, 기존 출석·투표·카탈로그·활성화·직책 권한의 행 수와 체크섬은 유지되었습니다. 잠금 대기와 배치 처리 중에도 매 발송 직전 현재 시각을 확인하여 마감 이후 알림을 차단합니다.

### 일회성 도움 요청

`HELP_REQUEST`는 요청·회원 지원·지원자 선택·진행·완료 확인을 독립적으로 제공합니다. 사용자 `/clubs/{clubId}/more/help-requests`, 운영 `/clubs/{clubId}/admin/more/help-requests`에서 사용합니다. 기존 DB에는 백엔드의 `semo_help_requests_apply.sql`과 `semo_help_requests_seed.sql`을 순서대로 적용해야 하며 최초에는 OFF입니다. 공개 범위·상태·권한·검증 계약은 [기능 가이드](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)의 일회성 도움 요청 절을 따릅니다.

### 마니또·비밀 친구

`MANITTO`는 참가 신청·양방향 제외 조건·비공개 일대일 배정·본인 확인·종료·공개를 독립적으로 제공합니다. 사용자 `/clubs/{clubId}/more/manitto`, 운영 `/clubs/{clubId}/admin/more/manitto`에서 사용하며 다른 More 기능이 필요하지 않습니다. 기존 DB에는 `semo_manitto_apply.sql` 이후 `semo_manitto_seed.sql`을 적용해야 하며 기본 OFF입니다. 2026-09-23 연결된 SEMO DB에 테이블 4개·기능 1개·권한 2개를 추가하고 기존 데이터·활성화·직책 권한 보존을 확인했습니다. 기본 OFF이며 애플리케이션 배포는 별도입니다. 공개 범위·권한·상태·검증 계약은 [기능 가이드](../semo-front-service/SEMO_MORE_FEATURE_GUIDE.md)의 마니또·비밀 친구 절을 따릅니다.
