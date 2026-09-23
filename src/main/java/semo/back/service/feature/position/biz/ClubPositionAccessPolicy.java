package semo.back.service.feature.position.biz;

import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class ClubPositionAccessPolicy {
    public static final String ACCESS_NONE = "NONE";
    public static final String ACCESS_VIEWER = "VIEWER";
    public static final String ACCESS_OPERATOR = "OPERATOR";
    public static final String ACCESS_MANAGER = "MANAGER";

    private static final int INITIAL_POLICY_VERSION = 1;

    private static final Map<String, FeatureAccessPolicy> FEATURE_POLICIES =
            Map.ofEntries(
                    Map.entry(
                            "NOTICE",
                            policy(
                                    level(
                                            ACCESS_OPERATOR,
                                            "콘텐츠 담당",
                                            "공지를 작성하고 본인이 작성한 공지를 수정·삭제합니다.",
                                            ClubCapability.NOTICE_CREATE,
                                            ClubCapability.NOTICE_UPDATE_SELF,
                                            ClubCapability.NOTICE_DELETE_SELF))),
                    Map.entry(
                            "POLL",
                            policy(
                                    level(
                                            ACCESS_OPERATOR,
                                            "투표 담당",
                                            "투표를 만들고 본인이 만든 투표를 수정·삭제합니다.",
                                            ClubCapability.POLL_CREATE,
                                            ClubCapability.POLL_UPDATE_SELF,
                                            ClubCapability.POLL_DELETE_SELF))),
                    Map.entry(
                            "SCHEDULE_MANAGE",
                            policy(
                                    level(
                                            ACCESS_OPERATOR,
                                            "일정 담당",
                                            "일정을 만들고 본인이 만든 일정을 수정·삭제합니다.",
                                            ClubCapability.SCHEDULE_CREATE,
                                            ClubCapability.SCHEDULE_UPDATE_SELF,
                                            ClubCapability.SCHEDULE_DELETE_SELF))),
                    Map.entry(
                            "ATTENDANCE",
                            policy(
                                    level(
                                            ACCESS_OPERATOR,
                                            "출석 담당",
                                            "일정별 실제 출석 상태와 확인 메모를 관리합니다.",
                                            ClubCapability.ATTENDANCE_MANAGE))),
                    Map.entry(
                            "TOURNAMENT_RECORD",
                            policyWithSensitivePermissions(
                                    List.of(
                                            level(
                                                    ACCESS_OPERATOR,
                                                    "대회 작성자",
                                                    "대회를 만들고 본인이 만든 대회를 수정·고정합니다.",
                                                    ClubCapability.TOURNAMENT_RECORD_CREATE,
                                                    ClubCapability.TOURNAMENT_RECORD_UPDATE_SELF,
                                                    ClubCapability.TOURNAMENT_RECORD_PIN),
                                            level(
                                                    ACCESS_MANAGER,
                                                    "대회 관리자",
                                                    "대회 작성 권한과 승인·반려 권한을 함께 가집니다.",
                                                    ClubCapability.TOURNAMENT_RECORD_CREATE,
                                                    ClubCapability.TOURNAMENT_RECORD_UPDATE_SELF,
                                                    ClubCapability.TOURNAMENT_RECORD_PIN,
                                                    ClubCapability.TOURNAMENT_RECORD_REVIEW)),
                                    ClubCapability.TOURNAMENT_RECORD_DELETE_ANY)),
                    Map.entry(
                            "BRACKET",
                            policyWithSensitivePermissions(
                                    List.of(
                                            level(
                                                    ACCESS_OPERATOR,
                                                    "대진표 작성자",
                                                    "대진표 초안을 만들고 본인이 만든 초안을 수정합니다.",
                                                    ClubCapability.BRACKET_CREATE,
                                                    ClubCapability.BRACKET_UPDATE_SELF),
                                            level(
                                                    ACCESS_MANAGER,
                                                    "대진표 관리자",
                                                    "대진표 작성 권한과 승인·반려 권한을 함께 가집니다.",
                                                    ClubCapability.BRACKET_CREATE,
                                                    ClubCapability.BRACKET_UPDATE_SELF,
                                                    ClubCapability.BRACKET_REVIEW)),
                                    ClubCapability.BRACKET_DELETE_ANY)),
                    Map.entry(
                            "FINANCE",
                            policyWithSensitivePermissions(
                                    List.of(
                                            level(
                                                    ACCESS_VIEWER,
                                                    "재정 조회자",
                                                    "재정 운영 화면과 납부 현황을 조회합니다.",
                                                    ClubCapability.FINANCE_VIEW),
                                            level(
                                                    ACCESS_OPERATOR,
                                                    "재정 운영자",
                                                    "재정 조회, 청구 발행, 지출 입력 업무를 수행합니다.",
                                                    ClubCapability.FINANCE_VIEW,
                                                    ClubCapability.FINANCE_BILLING_ISSUE,
                                                    ClubCapability.FINANCE_EXPENSE_CREATE)),
                                    ClubCapability.FINANCE_REQUEST_REVIEW,
                                    ClubCapability.FINANCE_PAYMENT_UPDATE,
                                    ClubCapability.FINANCE_EXPORT,
                                    ClubCapability.FINANCE_PERIOD_CLOSE)),
                    Map.entry(
                            "TODO",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "업무 조회자",
                                            "할 일 운영 화면과 담당 현황을 조회합니다.",
                                            ClubCapability.TODO_VIEW),
                                    level(
                                            ACCESS_OPERATOR,
                                            "업무 운영자",
                                            "할 일을 만들고 담당자와 진행 상태를 관리합니다.",
                                            ClubCapability.TODO_VIEW,
                                            ClubCapability.TODO_CREATE,
                                            ClubCapability.TODO_ASSIGN,
                                            ClubCapability.TODO_MANAGE_STATUS),
                                    level(
                                            ACCESS_MANAGER,
                                            "업무 관리자",
                                            "업무 운영 권한과 모든 할 일 삭제 권한을 함께 가집니다.",
                                            ClubCapability.TODO_VIEW,
                                            ClubCapability.TODO_CREATE,
                                            ClubCapability.TODO_ASSIGN,
                                            ClubCapability.TODO_MANAGE_STATUS,
                                            ClubCapability.TODO_DELETE_ANY))),
                    Map.entry(
                            "HANDOVER",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "인수인계 조회자",
                                            "인수인계 문서와 준비 현황을 조회합니다.",
                                            ClubCapability.HANDOVER_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "인수인계 관리자",
                                            "인수인계 문서를 조회하고 작성·수정·확정합니다.",
                                            ClubCapability.HANDOVER_VIEW,
                                            ClubCapability.HANDOVER_MANAGE))),
                    Map.entry(
                            "ACTIVITY_QUALIFICATION",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "활동 자격 조회자",
                                            "활동 자격 신청과 인정·갱신·취소 이력을 조회합니다.",
                                            ClubCapability.QUALIFICATION_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "활동 자격 심사 담당자",
                                            "모임의 인정 기준을 관리하고 다른 회원의 신청 심사·갱신·인정 취소를 처리합니다.",
                                            ClubCapability.QUALIFICATION_VIEW,
                                            ClubCapability.QUALIFICATION_MANAGE))),
                    Map.entry(
                            "LOCKER_ALLOCATION",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "사물함 조회자",
                                            "사물함 대기 순서와 배정·갱신·반환 이력을 조회합니다.",
                                            ClubCapability.LOCKER_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "사물함 배정 담당자",
                                            "사물함과 대기열을 관리하고 배정 제안·갱신·비움 확인을 처리합니다.",
                                            ClubCapability.LOCKER_VIEW,
                                            ClubCapability.LOCKER_MANAGE))),
                    Map.entry(
                            "VOLUNTEER_HOURS",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "봉사시간 조회자",
                                            "모임의 활동 시간 신청·증빙·인정과 정정 이력을 조회합니다.",
                                            ClubCapability.VOLUNTEER_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "봉사시간 확인 담당자",
                                            "다른 회원의 시간 신청을 확인·보완 요청하고 잘못된 인정을 취소합니다.",
                                            ClubCapability.VOLUNTEER_VIEW,
                                            ClubCapability.VOLUNTEER_MANAGE))),
                    Map.entry(
                            "SPONSORSHIP",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "후원·협력 조회자",
                                            "협력 조건과 제공 항목·증빙·이행 이력을 조회합니다.",
                                            ClubCapability.SPONSORSHIP_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "후원·협력 운영자",
                                            "협력 기간·배타 조건·담당 배정·증빙 검토·종료·갱신을 관리합니다.",
                                            ClubCapability.SPONSORSHIP_VIEW,
                                            ClubCapability.SPONSORSHIP_MANAGE))),
                    Map.entry(
                            "MEMBERSHIP_BENEFIT",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "회원 혜택 조회자",
                                            "혜택별 발급·사용과 정정 이력을 조회합니다.",
                                            ClubCapability.BENEFIT_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "회원 혜택 운영자",
                                            "혜택 조건과 사용 확인·정정·취소·만료를 관리합니다.",
                                            ClubCapability.BENEFIT_VIEW,
                                            ClubCapability.BENEFIT_MANAGE))),
                    Map.entry(
                            "MENTORING",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "멘토링 조회자",
                                            "참여 등록과 매칭·수락·종료 이력을 조회합니다.",
                                            ClubCapability.MENTORING_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "멘토링 운영자",
                                            "프로그램과 매칭 제안·기한 만료·관계 종료를 관리합니다. 수락은 각 당사자가 직접 합니다.",
                                            ClubCapability.MENTORING_VIEW,
                                            ClubCapability.MENTORING_MANAGE))),
                    Map.entry(
                            "CARPOOL",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "카풀 조회자",
                                            "이동별 좌석과 승차 신청·처리 이력을 조회합니다. 상세 집결 정보는 승인 당사자에게만 공개됩니다.",
                                            ClubCapability.CARPOOL_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "카풀 운영자",
                                            "승차 신청을 반려하거나 이동을 취소합니다. 승차 승인은 해당 운전자가 직접 처리합니다.",
                                            ClubCapability.CARPOOL_VIEW,
                                            ClubCapability.CARPOOL_MANAGE))),
                    Map.entry(
                            "SHIFT_DUTY",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "당번 조회자",
                                            "교대별 배정과 신청·대체 동의·처리 이력을 조회합니다.",
                                            ClubCapability.DUTY_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "당번 운영자",
                                            "교대를 만들고 공석 신청·대체 배정을 승인하며 운영을 마감합니다.",
                                            ClubCapability.DUTY_VIEW,
                                            ClubCapability.DUTY_MANAGE))),
                    Map.entry(
                            "FACILITY_MAINTENANCE",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "시설 조회자",
                                            "시설 점검과 고장·조치·확인 이력을 조회합니다.",
                                            ClubCapability.MAINTENANCE_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "시설 운영자",
                                            "시설 점검·담당 배정·복구 확인과 재작업을 관리합니다.",
                                            ClubCapability.MAINTENANCE_VIEW,
                                            ClubCapability.MAINTENANCE_MANAGE))),
                    Map.entry(
                            "CONSUMABLE_STOCK",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "재고 조회자",
                                            "소모품과 지급 신청·입출고 원장을 조회합니다.",
                                            ClubCapability.CONSUMABLE_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "재고 운영자",
                                            "소모품을 등록하고 입고·실사·지급을 처리합니다.",
                                            ClubCapability.CONSUMABLE_VIEW,
                                            ClubCapability.CONSUMABLE_MANAGE))),
                    Map.entry(
                            "EQUIPMENT_RENTAL",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "대여 조회자",
                                            "물품과 신청·대여·반납 현황을 조회합니다.",
                                            ClubCapability.EQUIPMENT_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "대여 운영자",
                                            "공용 물품을 등록하고 대여 신청·인도·반납을 처리합니다.",
                                            ClubCapability.EQUIPMENT_VIEW,
                                            ClubCapability.EQUIPMENT_MANAGE))),
                    Map.entry(
                            "SPACE_RESERVATION",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "공간 예약 조회자",
                                            "공간과 예약 신청·사용 현황을 조회합니다.",
                                            ClubCapability.RESERVATION_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "공간 예약 운영자",
                                            "공간을 등록하고 시간 중복을 확인해 예약을 승인·반려·종료합니다.",
                                            ClubCapability.RESERVATION_VIEW,
                                            ClubCapability.RESERVATION_MANAGE))),
                    Map.entry(
                            "MEMBER_MARKET",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "장터 조회자",
                                            "신고와 거래 처리 기록을 조회합니다.",
                                            ClubCapability.MARKET_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "장터 운영자",
                                            "게시 기준과 신고·공개 제한을 관리합니다.",
                                            ClubCapability.MARKET_VIEW,
                                            ClubCapability.MARKET_MANAGE))),
                    Map.entry(
                            "CLUB_EXCHANGE",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "교류 조회자",
                                            "우리 모임의 교류 신청과 제안을 조회합니다.",
                                            ClubCapability.EXCHANGE_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "교류 담당자",
                                            "모임을 대표해 교류를 작성·신청·제안하고 참가를 확정합니다.",
                                            ClubCapability.EXCHANGE_VIEW,
                                            ClubCapability.EXCHANGE_MANAGE))),
                    Map.entry(
                            "GUEST_VISIT",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "게스트 조회자",
                                            "게스트 신청과 승인 결과를 조회합니다.",
                                            ClubCapability.GUEST_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "게스트 운영자",
                                            "게스트 신청 승인·거절과 신청 정책을 관리합니다.",
                                            ClubCapability.GUEST_VIEW,
                                            ClubCapability.GUEST_MANAGE))),
                    Map.entry(
                            "ACTIVITY_ALBUM",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "앨범 조회자",
                                            "공개 검토와 삭제 요청 상태를 확인합니다.",
                                            ClubCapability.ALBUM_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "앨범 운영자",
                                            "앨범 공개와 대표 사진·검토·삭제 요청을 관리합니다.",
                                            ClubCapability.ALBUM_VIEW,
                                            ClubCapability.ALBUM_MANAGE))),
                    Map.entry(
                            "TRAINING_COURSE",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "레슨 조회자",
                                            "강의·레슨 소개와 공개 상태를 조회합니다.",
                                            ClubCapability.COURSE_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "레슨 운영자",
                                            "강사 배정과 강의·레슨 소개의 편집·공개를 관리합니다.",
                                            ClubCapability.COURSE_VIEW,
                                            ClubCapability.COURSE_MANAGE))),
                    Map.entry(
                            "RANDOM_WHEEL",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "돌림판 조회자",
                                            "모임 돌림판과 결과를 조회합니다.",
                                            ClubCapability.WHEEL_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "돌림판 운영자",
                                            "모임 돌림판을 수정하고 보관합니다.",
                                            ClubCapability.WHEEL_VIEW,
                                            ClubCapability.WHEEL_MANAGE))),
                    Map.entry(
                            "FREE_RAFFLE",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "추첨 조회자",
                                            "응모와 추첨 이력을 조회합니다.",
                                            ClubCapability.RAFFLE_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "추첨 운영자",
                                            "무료 응모와 추첨 및 재추첨을 운영합니다.",
                                            ClubCapability.RAFFLE_VIEW,
                                            ClubCapability.RAFFLE_MANAGE))),
                    Map.entry(
                            "MANITTO",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "마니또 조회자",
                                            "참가와 진행 현황을 조회합니다.",
                                            ClubCapability.MANITTO_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "마니또 운영자",
                                            "모집·비공개 배정·종료·공개를 운영합니다.",
                                            ClubCapability.MANITTO_VIEW,
                                            ClubCapability.MANITTO_MANAGE))),
                    Map.entry(
                            "HELP_REQUEST",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "도움 요청 조회자",
                                            "요청과 지원 이력을 조회합니다.",
                                            ClubCapability.HELP_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "도움 요청 운영자",
                                            "사유를 남겨 도움 요청을 운영 취소합니다.",
                                            ClubCapability.HELP_VIEW,
                                            ClubCapability.HELP_MANAGE))),
                    Map.entry(
                            "MEMBER_QA",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "Q&A 조회자",
                                            "질문과 운영 이력을 조회합니다.",
                                            ClubCapability.QA_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "Q&A 운영자",
                                            "질문과 답변을 숨기거나 복원합니다.",
                                            ClubCapability.QA_VIEW,
                                            ClubCapability.QA_MANAGE))),
                    Map.entry(
                            "SURVEY",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "설문 조회자",
                                            "설문 초안과 응답 결과를 조회합니다.",
                                            ClubCapability.SURVEY_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "설문 운영자",
                                            "설문 작성·배포·마감을 처리합니다.",
                                            ClubCapability.SURVEY_VIEW,
                                            ClubCapability.SURVEY_MANAGE))),
                    Map.entry(
                            "CLUB_RULES",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "회칙 조회자",
                                            "회칙 초안과 발행 이력·회원 확인 현황을 조회합니다.",
                                            ClubCapability.RULE_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "회칙 운영자",
                                            "회칙을 제정·개정하고 시행 예고 취소·종료를 처리합니다.",
                                            ClubCapability.RULE_VIEW,
                                            ClubCapability.RULE_MANAGE))),
                    Map.entry(
                            "DOCUMENT_LIBRARY",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "자료실 조회자",
                                            "문서 초안과 게시본·버전 이력을 조회합니다.",
                                            ClubCapability.DOCUMENT_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "자료실 운영자",
                                            "문서를 작성하고 새 버전을 게시하거나 보관합니다.",
                                            ClubCapability.DOCUMENT_VIEW,
                                            ClubCapability.DOCUMENT_MANAGE))),
                    Map.entry(
                            "GROUP_BUY",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "공동구매 조회자",
                                            "공동구매 옵션과 신청·배부 현황을 조회합니다.",
                                            ClubCapability.GROUP_BUY_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "공동구매 운영자",
                                            "공동구매를 등록하고 모집·마감·배부·종료를 처리합니다.",
                                            ClubCapability.GROUP_BUY_VIEW,
                                            ClubCapability.GROUP_BUY_MANAGE))),
                    Map.entry(
                            "LOST_FOUND",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "분실물 조회자",
                                            "등록 물품과 비공개 소유 확인 신청을 조회합니다.",
                                            ClubCapability.LOST_FOUND_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "분실물 운영자",
                                            "분실물 소유 확인 신청을 검토하고 반환·보관 종료를 처리합니다.",
                                            ClubCapability.LOST_FOUND_VIEW,
                                            ClubCapability.LOST_FOUND_MANAGE))),
                    Map.entry(
                            "DECISION_LOG",
                            policy(
                                    level(
                                            ACCESS_VIEWER,
                                            "결정 기록 조회자",
                                            "운영 결정 기록을 조회합니다.",
                                            ClubCapability.DECISION_VIEW),
                                    level(
                                            ACCESS_MANAGER,
                                            "결정 기록 관리자",
                                            "운영 결정 기록을 조회하고 작성·수정합니다.",
                                            ClubCapability.DECISION_VIEW,
                                            ClubCapability.DECISION_MANAGE))));

    private static final List<PositionTemplate> POSITION_TEMPLATES =
            List.of(
                    template(
                            "CONTENT_COORDINATOR",
                            "콘텐츠 담당",
                            "공지, 투표, 일정을 일관되게 운영합니다.",
                            "campaign",
                            "#904e00",
                            grant("NOTICE", ACCESS_OPERATOR),
                            grant("POLL", ACCESS_OPERATOR),
                            grant("SCHEDULE_MANAGE", ACCESS_OPERATOR)),
                    template(
                            "EVENT_COORDINATOR",
                            "행사 담당",
                            "일정, 출석, 대회와 대진표의 실무를 맡습니다.",
                            "event_available",
                            "#0053dd",
                            grant("SCHEDULE_MANAGE", ACCESS_OPERATOR),
                            grant("ATTENDANCE", ACCESS_OPERATOR),
                            grant("TOURNAMENT_RECORD", ACCESS_OPERATOR),
                            grant("BRACKET", ACCESS_OPERATOR)),
                    template(
                            "TREASURER",
                            "재정 담당",
                            "청구와 지출 입력을 담당하며 승인·마감 권한은 별도로 둡니다.",
                            "payments",
                            "#15803d",
                            grant("FINANCE", ACCESS_OPERATOR)),
                    template(
                            "OPERATIONS_LEAD",
                            "운영 책임자",
                            "업무, 인수인계와 결정 기록을 관리합니다.",
                            "admin_panel_settings",
                            "#7c3aed",
                            grant("TODO", ACCESS_MANAGER),
                            grant("HANDOVER", ACCESS_MANAGER),
                            grant("DECISION_LOG", ACCESS_MANAGER)));

    public ClubPositionAccessPolicy() {
        validatePolicies();
    }

    public Optional<FeatureAccessPolicy> findPolicy(String featureKey) {
        return Optional.ofNullable(FEATURE_POLICIES.get(featureKey));
    }

    public List<PositionTemplate> positionTemplates() {
        return POSITION_TEMPLATES;
    }

    public Set<ClubCapability> supportedCapabilities() {
        return FEATURE_POLICIES.values().stream()
                .flatMap(policy -> policy.supportedCapabilities().stream())
                .collect(Collectors.toUnmodifiableSet());
    }

    private void validatePolicies() {
        FEATURE_POLICIES.forEach(
                (featureKey, policy) -> {
                    if (policy.policyVersion() < 1) {
                        throw new IllegalStateException("직책 권한 정책 버전은 1 이상이어야 합니다: " + featureKey);
                    }

                    Set<String> levelKeys = new java.util.HashSet<>();
                    Set<ClubCapability> previousCapabilities = Set.of();

                    for (AccessLevel level : policy.accessLevels()) {
                        if (!levelKeys.add(level.accessLevel())) {
                            throw new IllegalStateException("직책 권한 수준이 중복되었습니다: " + featureKey);
                        }
                        if (!level.capabilities().stream()
                                .allMatch(
                                        capability -> featureKey.equals(capability.featureKey()))) {
                            throw new IllegalStateException(
                                    "다른 기능의 capability가 권한 정책에 포함되었습니다: " + featureKey);
                        }
                        if (!level.capabilities().containsAll(previousCapabilities)) {
                            throw new IllegalStateException(
                                    "직책 권한 수준은 이전 수준의 capability를 포함해야 합니다: " + featureKey);
                        }

                        previousCapabilities = level.capabilities();
                    }

                    if (!levelKeys.contains(ACCESS_NONE)) {
                        throw new IllegalStateException("권한 없음 수준이 누락되었습니다: " + featureKey);
                    }
                    if (!policy.sensitiveCapabilities().stream()
                            .allMatch(capability -> featureKey.equals(capability.featureKey()))) {
                        throw new IllegalStateException(
                                "다른 기능의 민감 capability가 포함되었습니다: " + featureKey);
                    }

                    Set<ClubCapability> regularCapabilities =
                            policy.accessLevels().stream()
                                    .flatMap(level -> level.capabilities().stream())
                                    .collect(Collectors.toSet());

                    if (policy.sensitiveCapabilities().stream()
                            .anyMatch(regularCapabilities::contains)) {
                        throw new IllegalStateException(
                                "민감 capability는 기본 운영 수준에 포함할 수 없습니다: " + featureKey);
                    }
                });

        for (PositionTemplate template : POSITION_TEMPLATES) {
            Set<String> featureKeys = new java.util.HashSet<>();

            for (TemplateGrant grant : template.grants()) {
                if (!featureKeys.add(grant.featureKey())) {
                    throw new IllegalStateException(
                            "직책 템플릿 기능이 중복되었습니다: " + template.templateKey());
                }

                FeatureAccessPolicy policy = FEATURE_POLICIES.get(grant.featureKey());
                boolean supportedLevel =
                        policy != null
                                && policy.accessLevels().stream()
                                        .anyMatch(
                                                level ->
                                                        level.accessLevel()
                                                                        .equals(grant.accessLevel())
                                                                && !ACCESS_NONE.equals(
                                                                        level.accessLevel()));

                if (!supportedLevel) {
                    throw new IllegalStateException(
                            "직책 템플릿에 지원하지 않는 운영 수준이 있습니다: " + template.templateKey());
                }
            }
        }
    }

    private static FeatureAccessPolicy policy(AccessLevel... accessLevels) {
        return policyWithSensitivePermissions(List.of(accessLevels));
    }

    private static FeatureAccessPolicy policyWithSensitivePermissions(
            List<AccessLevel> accessLevels, ClubCapability... sensitiveCapabilities) {
        List<AccessLevel> levelsWithNone = new java.util.ArrayList<>();

        levelsWithNone.add(
                new AccessLevel(ACCESS_NONE, "권한 없음", "이 기능의 운영 권한을 위임하지 않습니다.", Set.of()));
        levelsWithNone.addAll(accessLevels);

        return new FeatureAccessPolicy(
                INITIAL_POLICY_VERSION, levelsWithNone, List.of(sensitiveCapabilities));
    }

    private static AccessLevel level(
            String accessLevel,
            String displayName,
            String description,
            ClubCapability... capabilities) {
        return new AccessLevel(accessLevel, displayName, description, Set.of(capabilities));
    }

    private static PositionTemplate template(
            String templateKey,
            String displayName,
            String description,
            String iconName,
            String colorHex,
            TemplateGrant... grants) {
        return new PositionTemplate(
                templateKey, displayName, description, iconName, colorHex, List.of(grants));
    }

    private static TemplateGrant grant(String featureKey, String accessLevel) {
        return new TemplateGrant(featureKey, accessLevel);
    }

    public record FeatureAccessPolicy(
            int policyVersion,
            List<AccessLevel> accessLevels,
            List<ClubCapability> sensitiveCapabilities) {

        public FeatureAccessPolicy {
            accessLevels = List.copyOf(accessLevels);
            sensitiveCapabilities = List.copyOf(sensitiveCapabilities);
        }

        public Set<ClubCapability> supportedCapabilities() {
            Set<ClubCapability> capabilities = new LinkedHashSet<>();

            accessLevels.stream()
                    .flatMap(accessLevel -> accessLevel.capabilities().stream())
                    .forEach(capabilities::add);
            capabilities.addAll(sensitiveCapabilities);

            return Set.copyOf(capabilities);
        }

        public Set<String> supportedPermissionKeys() {
            return supportedCapabilities().stream()
                    .map(ClubCapability::permissionKey)
                    .collect(Collectors.toUnmodifiableSet());
        }

        public List<String> sensitivePermissionKeys() {
            return sensitiveCapabilities.stream().map(ClubCapability::permissionKey).toList();
        }
    }

    public record AccessLevel(
            String accessLevel,
            String displayName,
            String description,
            Set<ClubCapability> capabilities) {

        public AccessLevel {
            capabilities = Set.copyOf(capabilities);
        }

        public List<String> permissionKeys() {
            return capabilities.stream().map(ClubCapability::permissionKey).sorted().toList();
        }
    }

    public record PositionTemplate(
            String templateKey,
            String displayName,
            String description,
            String iconName,
            String colorHex,
            List<TemplateGrant> grants) {

        public PositionTemplate {
            grants = List.copyOf(grants);
        }
    }

    public record TemplateGrant(String featureKey, String accessLevel) {}
}
