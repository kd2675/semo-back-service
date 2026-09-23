package semo.back.service.feature.position.biz;

import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import semo.back.service.database.pub.entity.ClubPositionActivity;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;

@Component
@RequiredArgsConstructor
public class PositionActivitySourceResolver {
    private final MarketItemRepository marketItems;
    private final semo.back.service.feature.marketplace.biz.MarketAccessPolicy marketPolicy;
    private final semo.back.service.database.pub.repository.ClubExchangeRepository exchanges;
    private final semo.back.service.database.pub.repository.ExchangeParticipationRepository
            exchangeParticipants;
    private final GuestApplicationRepository guestApplications;
    private final ActivityAlbumRepository albums;
    private final CourseCohortRepository courses;
    private final TodoItemRepository todos;
    private final SurveyFormRepository surveys;
    private final ManittoCampaignRepository manittoCampaigns;
    private final HelpRequestRepository helpRequests;
    private final QaQuestionRepository qaQuestions;
    private final RaffleCampaignRepository raffles;
    private final ClubRuleRepository rules;
    private final ClubRuleVersionRepository ruleVersions;
    private final DocumentRecordRepository documents;
    private final DocumentVersionRepository versions;
    private final DecisionRecordRepository decisions;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;

    public record Source(String label, String targetPath) {}

    public Source resolve(
            ClubAccess access, Long positionId, ClubPositionActivity activity, boolean admin) {
        String type = activity.getResourceType();
        Long id = activity.getResourceId();

        if (type == null && activity.getTodoItemId() != null) {
            type = "TODO";
            id = activity.getTodoItemId();
        }

        return resolve(access, positionId, type, id, activity.getResourceVersion(), admin);
    }

    public Source resolve(
            ClubAccess access,
            Long positionId,
            String type,
            Long id,
            Integer version,
            boolean admin) {
        if (type == null || id == null) {
            return null;
        }

        Long clubId = access.club().getClubId();
        String base = "/clubs/" + clubId + (admin ? "/admin/more/" : "/more/");

        return switch (type) {
            case "TODO" -> {
                if (!features.isFeatureEnabled(clubId, "TODO")) {
                    yield null;
                }

                var todo = todos.findByTodoItemIdAndClubId(id, clubId).orElse(null);

                // Feature-wide operator activity must not expose someone else's personal task to a
                // successor.
                if (todo == null || !positionId.equals(todo.getResponsiblePositionId())) {
                    yield null;
                }

                yield new Source(
                        "업무 내용과 처리 기록",
                        base
                                + (admin ? "roles/activity" : "roles")
                                + "?positionId="
                                + positionId
                                + "&todoId="
                                + id);
            }
            case "MARKET_ITEM" -> {
                if (!features.isFeatureEnabled(clubId, "MEMBER_MARKET")) {
                    yield null;
                }

                var item = marketItems.findByItemIdAndClubId(id, clubId).orElse(null);

                if (item == null) {
                    yield null;
                }

                try {
                    marketPolicy.visible(access, item, admin);
                } catch (semo.back.service.common.exception.SemoException e) {
                    yield null;
                }

                yield new Source("회원 장터 기록", base + "marketplace/" + id);
            }
            case "CLUB_EXCHANGE" -> {
                if (!features.isFeatureEnabled(clubId, "CLUB_EXCHANGE")) {
                    yield null;
                }

                var e = exchanges.findById(id).orElse(null);

                if (e == null) {
                    yield null;
                }

                boolean host = e.getClubId().equals(clubId);
                var p = exchangeParticipants.findByExchangeIdAndClubId(id, clubId).orElse(null);

                if (admin) {
                    if (!canRead(
                                    access,
                                    ClubCapability.EXCHANGE_VIEW,
                                    ClubCapability.EXCHANGE_MANAGE)
                            || !host && p == null) {
                        yield null;
                    }
                } else if (!host && (p == null || !"CONFIRMED".equals(p.getStatusCode()))) {
                    yield null;
                }

                yield new Source("모임 간 교류", base + "exchanges/" + id);
            }
            case "GUEST_APPLICATION" -> {
                if (!admin
                        || !features.isFeatureEnabled(clubId, "GUEST_VISIT")
                        || !canRead(
                                access, ClubCapability.GUEST_VIEW, ClubCapability.GUEST_MANAGE)) {
                    yield null;
                }

                if (guestApplications.findByApplicationIdAndClubId(id, clubId).isEmpty()) {
                    yield null;
                }

                yield new Source("게스트 신청", base + "guests/" + id);
            }
            case "ALBUM" -> {
                if (!features.isFeatureEnabled(clubId, "ACTIVITY_ALBUM")) {
                    yield null;
                }

                var album = albums.findByAlbumIdAndClubId(id, clubId).orElse(null);

                if (album == null
                        || (admin
                                ? !canRead(
                                        access,
                                        ClubCapability.ALBUM_VIEW,
                                        ClubCapability.ALBUM_MANAGE)
                                : !"PUBLISHED".equals(album.getStatusCode()))) {
                    yield null;
                }

                yield new Source("활동 앨범", base + "albums/" + id);
            }
            case "COURSE" -> {
                if (!features.isFeatureEnabled(clubId, "TRAINING_COURSE")) {
                    yield null;
                }

                var course = courses.findByCohortIdAndClubId(id, clubId).orElse(null);

                if (course == null
                        || (admin
                                ? !canRead(
                                        access,
                                        ClubCapability.COURSE_VIEW,
                                        ClubCapability.COURSE_MANAGE)
                                : !java.util.Set.of("PUBLISHED", "OPEN", "ACTIVE")
                                        .contains(course.getStatusCode()))) {
                    yield null;
                }

                yield new Source("강의·레슨 안내", base + "courses/" + id);
            }
            case "RAFFLE" -> {
                if (!features.isFeatureEnabled(clubId, "FREE_RAFFLE")) {
                    yield null;
                }

                var raffle =
                        raffles.findByRaffleIdAndClubIdAndDeletedFalse(id, clubId).orElse(null);

                if (raffle == null
                        || (admin
                                ? !canRead(
                                        access,
                                        ClubCapability.RAFFLE_VIEW,
                                        ClubCapability.RAFFLE_MANAGE)
                                : "DRAFT".equals(raffle.getStatusCode()))) {
                    yield null;
                }

                yield new Source("무료 추첨", base + "raffles/" + id);
            }
            case "MANITTO" -> {
                if (!features.isFeatureEnabled(clubId, "MANITTO")) {
                    yield null;
                }

                var campaign = manittoCampaigns.findByManittoIdAndClubId(id, clubId).orElse(null);

                if (campaign == null
                        || (admin
                                && !canRead(
                                        access,
                                        ClubCapability.MANITTO_VIEW,
                                        ClubCapability.MANITTO_MANAGE))) {
                    yield null;
                }

                yield new Source("마니또·비밀 친구", base + "manitto/" + id);
            }
            case "HELP_REQUEST" -> {
                if (!features.isFeatureEnabled(clubId, "HELP_REQUEST")) {
                    yield null;
                }

                var request = helpRequests.findByHelpRequestIdAndClubId(id, clubId).orElse(null);

                if (request == null
                        || (admin
                                && !canRead(
                                        access,
                                        ClubCapability.HELP_VIEW,
                                        ClubCapability.HELP_MANAGE))) {
                    yield null;
                }

                yield new Source("일회성 도움 요청", base + "help-requests/" + id);
            }
            case "QA" -> {
                if (!features.isFeatureEnabled(clubId, "MEMBER_QA")) {
                    yield null;
                }

                var question =
                        qaQuestions
                                .findByQuestionIdAndClubIdAndDeletedFalse(id, clubId)
                                .orElse(null);

                if (question == null
                        || (admin
                                ? !canRead(access, ClubCapability.QA_VIEW, ClubCapability.QA_MANAGE)
                                : question.isHidden())) {
                    yield null;
                }

                yield new Source("회원 Q&A", base + "questions/" + id);
            }
            case "SURVEY" -> {
                if (!features.isFeatureEnabled(clubId, "SURVEY")) {
                    yield null;
                }

                var survey =
                        surveys.findBySurveyIdAndClubIdAndDeletedFalse(id, clubId).orElse(null);

                if (survey == null
                        || (admin
                                ? !canRead(
                                        access,
                                        ClubCapability.SURVEY_VIEW,
                                        ClubCapability.SURVEY_MANAGE)
                                : "DRAFT".equals(survey.getStatusCode()))) {
                    yield null;
                }

                yield new Source("설문조사", base + "surveys/" + id);
            }
            case "RULE" -> {
                if (!features.isFeatureEnabled(clubId, "CLUB_RULES")) {
                    yield null;
                }

                var rule = rules.findByRuleIdAndClubId(id, clubId).orElse(null);

                if (rule == null
                        || (admin
                                ? !canRead(
                                        access,
                                        ClubCapability.RULE_VIEW,
                                        ClubCapability.RULE_MANAGE)
                                : rule.getLastVersion() == 0)) {
                    yield null;
                }

                if (version != null
                        && ruleVersions
                                .findByRuleIdAndClubIdAndVersionNumber(id, clubId, version)
                                .isEmpty()) {
                    yield null;
                }

                yield new Source(
                        version == null ? "회칙과 개정 이력" : "당시 회칙 제" + version + "판",
                        base + "rules/" + id + (version == null ? "" : "?version=" + version));
            }
            case "DOCUMENT" -> {
                if (!features.isFeatureEnabled(clubId, "DOCUMENT_LIBRARY")) {
                    yield null;
                }

                var document = documents.findByDocumentIdAndClubId(id, clubId).orElse(null);

                if (document == null
                        || (admin
                                ? !canRead(
                                        access,
                                        ClubCapability.DOCUMENT_VIEW,
                                        ClubCapability.DOCUMENT_MANAGE)
                                : !"PUBLISHED".equals(document.getStatusCode()))) {
                    yield null;
                }

                if (version != null
                        && versions.findByDocumentIdAndClubIdAndVersionNumber(id, clubId, version)
                                .isEmpty()) {
                    yield null;
                }

                yield new Source(
                        version == null ? "현재 문서 원본" : "당시 발행본 v" + version,
                        base + "documents/" + id + (version == null ? "" : "?version=" + version));
            }
            case "DECISION" -> {
                if (!features.isFeatureEnabled(clubId, "DECISION_LOG")) {
                    yield null;
                }

                var decision =
                        decisions
                                .findByDecisionRecordIdAndClubIdAndDeletedFalse(id, clubId)
                                .orElse(null);

                if (decision == null || decision.isDeleted()) {
                    yield null;
                }

                if (admin
                        ? !canRead(
                                access,
                                ClubCapability.DECISION_VIEW,
                                ClubCapability.DECISION_MANAGE)
                        : !("MEMBERS".equals(decision.getVisibilityScope())
                                && Set.of("CONFIRMED", "SUPERSEDED")
                                        .contains(decision.getStatusCode()))) {
                    yield null;
                }

                yield new Source(
                        "판단 근거와 후속 업무",
                        base
                                + "decisions"
                                + (admin
                                                && Set.of("SUPERSEDED", "ARCHIVED")
                                                        .contains(decision.getStatusCode())
                                        ? "?view=history"
                                        : "")
                                + "#decision-"
                                + id);
            }
            default -> null;
        };
    }

    private boolean canRead(ClubAccess access, ClubCapability view, ClubCapability manage) {
        return access.isAdmin()
                || permissions.hasPermission(access, view)
                || permissions.hasPermission(access, manage);
    }
}
