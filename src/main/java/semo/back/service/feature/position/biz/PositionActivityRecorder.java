package semo.back.service.feature.position.biz;

import java.time.LocalDateTime;
import java.util.*;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.database.pub.entity.ClubPositionActivity;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.activity.biz.ClubActivityActorResolver;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager")
public class PositionActivityRecorder {
    private final ClubActivityActorResolver actors;
    private final ClubMemberPositionRepository assignments;
    private final ClubMemberPositionHistoryRepository histories;
    private final ClubPositionRepository positions;
    private final ClubPositionFeatureGrantRepository grants;
    private final ClubPositionActivityRepository activities;
    private final TodoItemRepository todos;

    public record Role(Long id, Long historyId, String name) {}

    public record Context(
            Long clubId,
            Long actorId,
            String actorName,
            String feature,
            List<Role> roles,
            LocalDateTime occurredAt) {}

    /**
     * 작업 직전 담당자의 이름과 관련 직책·담당 기간을 포착한다.
     *
     * 처리 규칙: 활성 직책 중 대상 기능을 위임받은 직책을 선택하며 직책 지정 업무의 귀속 판단을 위해 TODO 작업은 별도로 후보에 포함한다.
     */
    public Context capture(Long clubId, String userKey, String subject) {
        String feature = feature(subject);

        if (clubId == null || feature == null) {
            return null;
        }

        var actor = actors.resolve(clubId, userKey);

        if (actor.actorClubMemberId() == null) {
            return null;
        }

        var assigned = assignments.findByClubMemberId(actor.actorClubMemberId());
        var relevant = new ArrayList<Role>();

        for (var assignment : assigned) {
            var position =
                    positions
                            .findByClubPositionIdAndClubId(assignment.getClubPositionId(), clubId)
                            .orElse(null);

            if (position == null || !position.isActive()) {
                continue;
            }

            boolean related =
                    grants.findByClubPositionId(position.getClubPositionId()).stream()
                            .anyMatch(
                                    g ->
                                            g.getFeatureKey().equals(feature)
                                                    && !"NONE".equals(g.getAccessLevel()));

            // 직책 지정 업무는 기능 전체 운영 권한이 없어도 아래 기록 단계에서 해당 직책에 귀속한다.
            if (related || "TODO".equals(feature)) {
                var history =
                        histories
                                .findOpenHistories(
                                        actor.actorClubMemberId(), position.getClubPositionId())
                                .stream()
                                .findFirst()
                                .orElse(null);

                relevant.add(
                        new Role(
                                position.getClubPositionId(),
                                history == null ? null : history.getClubMemberPositionHistoryId(),
                                position.getDisplayName()));
            }
        }

        return new Context(
                clubId,
                actor.actorClubProfileId(),
                actor.actorDisplayName(),
                feature,
                List.copyOf(relevant),
                LocalDateTime.now());
    }

    /**
     * 성공한 작업을 담당 직책의 연속 활동 기록에 귀속시킨다.
     *
     * 처리 규칙: 담당 직책이 명시된 업무는 해당 직책에 우선 기록하고, 그 외 작업은 포착한 기능 관련 직책별로 기록한다.
     *
     * 주의: 작업자가 현재 해당 직책을 맡지 않았어도 직책 지정 업무의 처리 기록은 그 직책에 남는다.
     */
    public void record(Context context, String subject, String action, String detail, Long todoId) {
        if (context == null) {
            return;
        }

        var todo =
                todoId == null
                        ? null
                        : todos.findByTodoItemIdAndClubId(todoId, context.clubId()).orElse(null);

        if ("TODO".equals(context.feature())
                && todo != null
                && todo.getResponsiblePositionId() != null) {
            var position =
                    positions
                            .findByClubPositionIdAndClubId(
                                    todo.getResponsiblePositionId(), context.clubId())
                            .orElse(null);

            if (position == null) {
                return;
            }

            var held =
                    context.roles().stream()
                            .filter(role -> role.id().equals(position.getClubPositionId()))
                            .findFirst()
                            .orElse(null);

            append(
                    context.clubId(),
                    position.getClubPositionId(),
                    held == null ? null : held.historyId(),
                    context.actorId(),
                    context.actorName(),
                    held == null ? position.getDisplayName() : held.name(),
                    context.feature(),
                    action,
                    subject,
                    detail,
                    todoId,
                    context.occurredAt());

            return;
        }

        for (Role role : context.roles()) {
            if ("TODO".equals(context.feature())) {
                if (todo != null && todo.getResponsiblePositionId() != null) {
                    if (!role.id().equals(todo.getResponsiblePositionId())) {
                        continue;
                    }
                } else if (grants.findByClubPositionId(role.id()).stream()
                        .noneMatch(
                                g ->
                                        "TODO".equals(g.getFeatureKey())
                                                && !"NONE".equals(g.getAccessLevel()))) {
                    continue;
                }
            }

            append(
                    context.clubId(),
                    role.id(),
                    role.historyId(),
                    context.actorId(),
                    context.actorName(),
                    role.name(),
                    context.feature(),
                    action,
                    subject,
                    detail,
                    todoId,
                    context.occurredAt());
        }
    }

    /**
     * 당시 담당자·직책명과 원본 참조를 직책 활동 원장에 저장한다.
     *
     * 처리 규칙: 현재 요청의 사용자·운영자 사용 모드를 포함하며 원본 컨텍스트가 없으면 업무 ID를 참조로 사용한다.
     */
    public void append(
            Long clubId,
            Long positionId,
            Long historyId,
            Long actorId,
            String actorName,
            String positionName,
            String feature,
            String action,
            String subject,
            String detail,
            Long todoId,
            LocalDateTime at) {
        var source =
                semo.back.service.feature.activity.biz.ClubActivityContextHolder.currentSnapshot()
                        .source();

        activities.save(
                ClubPositionActivity.builder()
                        .clubId(clubId)
                        .clubPositionId(positionId)
                        .assignmentHistoryId(historyId)
                        .actorMode(
                                semo.back.service.feature.activity.biz.ClubUsageContext
                                        .currentMode())
                        .actorClubProfileId(actorId)
                        .actorName(limit(actorName, 100))
                        .positionName(limit(positionName, 100))
                        .featureKey(feature)
                        .actionCode(limit(action, 100))
                        .subject(limit(subject, 100))
                        .detailText(limit(detail, 500))
                        .todoItemId(todoId)
                        .resourceType(
                                source == null ? (todoId == null ? null : "TODO") : source.type())
                        .resourceId(source == null ? todoId : source.id())
                        .resourceVersion(source == null ? null : source.version())
                        .occurredAt(at)
                        .build());
    }

    private String limit(String value, int max) {
        if (value == null || value.isBlank()) {
            return "기록";
        }

        return value.substring(0, Math.min(value.length(), max));
    }

    public static String feature(String subject) {
        return switch (subject) {
            case "공지관리" -> "NOTICE";
            case "일정관리" -> "SCHEDULE_MANAGE";
            case "투표관리" -> "POLL";
            case "일정출석" -> "ATTENDANCE";
            case "할 일", "할 일관리" -> "TODO";
            case "재정관리" -> "FINANCE";
            case "회의록·결정" -> "DECISION_LOG";
            case "회원 장터" -> "MEMBER_MARKET";
            case "모임 간 교류" -> "CLUB_EXCHANGE";
            case "게스트 참여" -> "GUEST_VISIT";
            case "활동 앨범" -> "ACTIVITY_ALBUM";
            case "강습·교육", "월 레슨", "강의·레슨 안내" -> "TRAINING_COURSE";
            case "무료 추첨" -> "FREE_RAFFLE";
            case "마니또·비밀 친구" -> "MANITTO";
            case "일회성 도움 요청" -> "HELP_REQUEST";
            case "회원 Q&A" -> "MEMBER_QA";
            case "설문조사" -> "SURVEY";
            case "모임 회칙" -> "CLUB_RULES";
            case "문서자료실" -> "DOCUMENT_LIBRARY";
            case "대진표" -> "BRACKET";
            case "대회관리" -> "TOURNAMENT_RECORD";
            case "물품대여" -> "EQUIPMENT_RENTAL";
            case "공간예약" -> "SPACE_RESERVATION";
            case "공동구매", "공동구매 신청", "공동구매 배부" -> "GROUP_BUY";
            case "분실물", "분실물 보관", "분실물 인계", "분실물 찾기", "분실물 확인" -> "LOST_FOUND";
            case "소모품 입출고", "소모품 재고", "소모품 지급 신청", "소모품 지급 처리" -> "CONSUMABLE_STOCK";
            case "시설 고장 접수", "시설 수리 처리", "시설 점검", "시설 점검·수리" -> "FACILITY_MAINTENANCE";
            case "교대·당번", "교대·당번 처리" -> "SHIFT_DUTY";
            case "카풀", "카풀 처리" -> "CARPOOL";
            case "멘토링 처리", "멘토링 프로그램" -> "MENTORING";
            case "회원 혜택", "회원 혜택 처리" -> "MEMBERSHIP_BENEFIT";
            case "후원·협력 제공 항목", "후원·협력 처리", "후원·협력 협약" -> "SPONSORSHIP";
            case "봉사·활동 시간" -> "VOLUNTEER_HOURS";
            case "사물함 배정" -> "LOCKER_ALLOCATION";
            case "활동 자격·수료" -> "ACTIVITY_QUALIFICATION";
            case "가입신청" -> "JOIN_REQUEST";
            case "피드백", "피드백관리" -> "FEEDBACK";
            case "회원디렉터리" -> "MEMBER_DIRECTORY";
            case "직책관리", "멤버관리", "기능관리", "모임관리" -> "ROLE_MANAGEMENT";
            case "인수인계", "운영임기", "집행부구성" -> "HANDOVER";
            default -> null;
        };
    }
}
