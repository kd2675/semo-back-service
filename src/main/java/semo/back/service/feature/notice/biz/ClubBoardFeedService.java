package semo.back.service.feature.notice.biz;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubBoardItem;
import semo.back.service.database.pub.entity.ClubNotice;
import semo.back.service.database.pub.entity.ClubScheduleEvent;
import semo.back.service.database.pub.entity.ClubScheduleVote;
import semo.back.service.database.pub.entity.TournamentRecord;
import semo.back.service.database.pub.repository.ClubBoardItemRepository;
import semo.back.service.database.pub.repository.ClubNoticeRepository;
import semo.back.service.database.pub.repository.ClubScheduleEventRepository;
import semo.back.service.database.pub.repository.ClubScheduleVoteRepository;
import semo.back.service.database.pub.repository.TournamentRecordRepository;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.contentread.biz.ClubContentReadService;
import semo.back.service.feature.notice.vo.ClubBoardFeedItemResponse;
import semo.back.service.feature.notice.vo.ClubNoticeFeedResponse;
import semo.back.service.feature.notice.vo.ClubNoticeSummaryResponse;
import semo.back.service.feature.schedule.biz.ClubScheduleService;
import semo.back.service.feature.schedule.biz.policy.ClubSchedulePermissionService;
import semo.back.service.feature.poll.biz.ClubPollPermissionService;
import semo.back.service.feature.schedule.vo.ScheduleEventSummaryResponse;
import semo.back.service.feature.schedule.vo.ScheduleVoteSummaryResponse;
import semo.back.service.feature.tournament.biz.ClubTournamentService;
import semo.back.service.feature.tournament.biz.policy.ClubTournamentPermissionService;
import semo.back.service.feature.tournament.vo.TournamentSummaryResponse;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClubBoardFeedService {
    private static final int DEFAULT_PAGE_SIZE = 10;
    private static final int MAX_PAGE_SIZE = 30;
    private static final String CONTENT_NOTICE = "NOTICE";
    private static final String CONTENT_SCHEDULE_EVENT = "SCHEDULE_EVENT";
    private static final String CONTENT_SCHEDULE_VOTE = "SCHEDULE_VOTE";
    private static final String CONTENT_TOURNAMENT = "TOURNAMENT";
    private static final String FEATURE_NOTICE = "NOTICE";
    private static final String FEATURE_POLL = "POLL";
    private static final String FEATURE_SCHEDULE_MANAGE = "SCHEDULE_MANAGE";
    private static final String FEATURE_TOURNAMENT_RECORD = "TOURNAMENT_RECORD";

    private final ClubBoardTimelineQuery timeline;
    private final ClubAccessResolver clubAccessResolver;
    private final ClubFeatureService clubFeatureService;
    private final ClubBoardItemRepository clubBoardItemRepository;
    private final ClubNoticeRepository clubNoticeRepository;
    private final ClubScheduleEventRepository clubScheduleEventRepository;
    private final ClubScheduleVoteRepository clubScheduleVoteRepository;
    private final TournamentRecordRepository tournamentRecordRepository;
    private final ClubContentReadService clubContentReadService;
    private final ClubNoticeService clubNoticeService;
    private final ClubNoticePermissionService clubNoticePermissionService;
    private final ClubScheduleService clubScheduleService;
    private final ClubSchedulePermissionService clubSchedulePermissionService;
    private final ClubPollPermissionService clubPollPermissionService;
    private final ClubTournamentService clubTournamentService;
    private final ClubTournamentPermissionService clubTournamentPermissionService;

    /**
     * 게시판 공유 항목에 원본 요약·읽음 수·작성 권한을 결합한다.
     *
     * 처리 규칙: 현재 활성 기능에 따라 원본을 조회하고 접근할 수 없는 항목을 제외하되 다음 커서는 실제 읽은 공유 행을 기준으로 계산한다.
     */
    public ClubNoticeFeedResponse getBoardFeed(
            Long clubId,
            String userKey,
            String query,
            boolean pinnedOnly,
            Long cursorBoardItemId,
            Integer size) {
        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        Set<String> enabledFeatureKeys = clubFeatureService.getEnabledFeatureKeys(clubId);

        int pageSize = normalizePageSize(size);
        List<ClubBoardItem> rows =
                clubBoardItemRepository.findFeedItems(
                        clubId,
                        normalizeQuery(query),
                        pinnedOnly,
                        normalizeCursorBoardItemId(cursorBoardItemId),
                        PageRequest.of(0, pageSize + 1));

        boolean hasNext = rows.size() > pageSize;
        List<ClubBoardItem> pageRows = hasNext ? rows.subList(0, pageSize) : rows;
        Map<Long, ClubNoticeSummaryResponse> noticeById =
                loadNoticeSummaries(access, pageRows, enabledFeatureKeys);
        Map<Long, ScheduleEventSummaryResponse> eventById =
                loadEventSummaries(access, pageRows, enabledFeatureKeys);
        Map<Long, ScheduleVoteSummaryResponse> voteById =
                loadVoteSummaries(access, pageRows, enabledFeatureKeys);
        Map<Long, TournamentSummaryResponse> tournamentById =
                loadTournamentSummaries(access, pageRows, enabledFeatureKeys);
        Map<Long, Integer> readCountByBoardItemId =
                clubContentReadService.getBoardReadCounts(
                        pageRows.stream().map(ClubBoardItem::getBoardItemId).toList());

        List<ClubBoardFeedItemResponse> items =
                pageRows.stream()
                        .map(
                                row ->
                                        toBoardFeedItemResponse(
                                                row,
                                                readCountByBoardItemId,
                                                noticeById,
                                                eventById,
                                                voteById,
                                                tournamentById))
                        .filter(item -> item != null)
                        .toList();

        ClubBoardItem lastRow = hasNext ? pageRows.get(pageRows.size() - 1) : null;

        return new ClubNoticeFeedResponse(
                access.club().getClubId(),
                access.club().getName(),
                access.isAdmin(),
                enabledFeatureKeys.contains(FEATURE_NOTICE)
                        && clubNoticePermissionService.canCreateNotice(access),
                enabledFeatureKeys.contains(FEATURE_SCHEDULE_MANAGE)
                        && clubSchedulePermissionService.canCreateSchedule(access),
                enabledFeatureKeys.contains(FEATURE_POLL)
                        && clubPollPermissionService.canCreatePoll(access),
                enabledFeatureKeys.contains(FEATURE_TOURNAMENT_RECORD)
                        && clubTournamentPermissionService.canCreateTournament(access),
                items,
                lastRow == null ? null : lastRow.getBoardItemId(),
                hasNext);
    }

    /**
     * 게시판 원본과 더보기 콘텐츠를 하나의 커서 타임라인으로 구성한다.
     *
     * 처리 규칙: 통합 조회 순서를 유지하면서 각 원본 요약·읽음 수를 결합하고 활성 기능과 회원 권한에 맞는 작성 가능 종류를 반환한다.
     */
    public ClubNoticeFeedResponse getTimeline(
            Long clubId,
            String userKey,
            String query,
            String kind,
            boolean pinnedOnly,
            String cursor,
            Integer size) {
        var access = clubAccessResolver.requireActiveMember(clubId, userKey);
        var enabled = clubFeatureService.getEnabledFeatureKeys(clubId);
        var page =
                timeline.find(
                        clubId, enabled, kind, query, pinnedOnly, cursor, normalizePageSize(size));
        var rows =
                clubBoardItemRepository.findAllById(
                        page.entries().stream()
                                .map(ClubBoardTimelineQuery.Entry::boardItemId)
                                .filter(Objects::nonNull)
                                .toList());
        var notices = loadNoticeSummaries(access, rows, enabled);
        var events = loadEventSummaries(access, rows, enabled);
        var votes = loadVoteSummaries(access, rows, enabled);
        var tournaments = loadTournamentSummaries(access, rows, enabled);
        var reads =
                clubContentReadService.getBoardReadCounts(
                        rows.stream().map(ClubBoardItem::getBoardItemId).toList());
        var byId =
                rows.stream()
                        .collect(
                                Collectors.toMap(
                                        ClubBoardItem::getBoardItemId, Function.identity()));
        var items =
                page.entries().stream()
                        .map(
                                entry -> {
                                    if (entry.featureItem() != null) {
                                        return new ClubBoardFeedItemResponse(
                                                null,
                                                0,
                                                entry.featureItem().featureKey(),
                                                null,
                                                null,
                                                null,
                                                null,
                                                entry.featureItem());
                                    }

                                    var row = byId.get(entry.boardItemId());

                                    return row == null
                                            ? null
                                            : toBoardFeedItemResponse(
                                                    row,
                                                    reads,
                                                    notices,
                                                    events,
                                                    votes,
                                                    tournaments);
                                })
                        .filter(Objects::nonNull)
                        .toList();

        return new ClubNoticeFeedResponse(
                clubId,
                access.club().getName(),
                access.isAdmin(),
                enabled.contains(FEATURE_NOTICE)
                        && clubNoticePermissionService.canCreateNotice(access),
                enabled.contains(FEATURE_SCHEDULE_MANAGE)
                        && clubSchedulePermissionService.canCreateSchedule(access),
                enabled.contains(FEATURE_POLL) && clubPollPermissionService.canCreatePoll(access),
                enabled.contains(FEATURE_TOURNAMENT_RECORD)
                        && clubTournamentPermissionService.canCreateTournament(access),
                items,
                null,
                page.nextCursor() != null,
                page.nextCursor(),
                page.kinds());
    }

    private Map<Long, ClubNoticeSummaryResponse> loadNoticeSummaries(
            ClubAccessResolver.ClubAccess access,
            List<ClubBoardItem> rows,
            Set<String> enabledFeatureKeys) {
        if (!enabledFeatureKeys.contains(FEATURE_NOTICE)) {
            return Map.of();
        }

        List<Long> noticeIds =
                rows.stream()
                        .filter(row -> CONTENT_NOTICE.equals(row.getContentType()))
                        .map(ClubBoardItem::getContentId)
                        .toList();

        if (noticeIds.isEmpty()) {
            return Map.of();
        }

        Map<Long, ClubNotice> noticeById =
                clubNoticeRepository.findAllByNoticeIdIn(noticeIds).stream()
                        .filter(notice -> !notice.isDeleted())
                        .collect(Collectors.toMap(ClubNotice::getNoticeId, Function.identity()));
        List<ClubNotice> noticesInOrder =
                noticeIds.stream().map(noticeById::get).filter(notice -> notice != null).toList();

        return clubNoticeService.toNoticeSummaries(access, noticesInOrder).stream()
                .collect(
                        Collectors.toMap(
                                ClubNoticeSummaryResponse::noticeId,
                                Function.identity(),
                                (left, right) -> left,
                                LinkedHashMap::new));
    }

    private Map<Long, ScheduleEventSummaryResponse> loadEventSummaries(
            ClubAccessResolver.ClubAccess access,
            List<ClubBoardItem> rows,
            Set<String> enabledFeatureKeys) {
        if (!enabledFeatureKeys.contains(FEATURE_SCHEDULE_MANAGE)) {
            return Map.of();
        }

        List<Long> eventIds =
                rows.stream()
                        .filter(row -> CONTENT_SCHEDULE_EVENT.equals(row.getContentType()))
                        .map(ClubBoardItem::getContentId)
                        .toList();

        if (eventIds.isEmpty()) {
            return Map.of();
        }

        Map<Long, ClubScheduleEvent> eventById =
                clubScheduleEventRepository.findAllByEventIdIn(eventIds).stream()
                        .filter(event -> !"CANCELLED".equals(event.getEventStatus()))
                        .collect(
                                Collectors.toMap(
                                        ClubScheduleEvent::getEventId, Function.identity()));
        List<ClubScheduleEvent> eventsInOrder =
                eventIds.stream().map(eventById::get).filter(event -> event != null).toList();

        return clubScheduleService.getEventSummariesForHome(access, eventsInOrder).stream()
                .collect(
                        Collectors.toMap(
                                ScheduleEventSummaryResponse::eventId,
                                Function.identity(),
                                (left, right) -> left,
                                LinkedHashMap::new));
    }

    private Map<Long, ScheduleVoteSummaryResponse> loadVoteSummaries(
            ClubAccessResolver.ClubAccess access,
            List<ClubBoardItem> rows,
            Set<String> enabledFeatureKeys) {
        if (!enabledFeatureKeys.contains(FEATURE_POLL)) {
            return Map.of();
        }

        List<Long> voteIds =
                rows.stream()
                        .filter(row -> CONTENT_SCHEDULE_VOTE.equals(row.getContentType()))
                        .map(ClubBoardItem::getContentId)
                        .toList();

        if (voteIds.isEmpty()) {
            return Map.of();
        }

        Map<Long, ClubScheduleVote> voteById =
                clubScheduleVoteRepository.findAllByVoteIdIn(voteIds).stream()
                        .collect(
                                Collectors.toMap(ClubScheduleVote::getVoteId, Function.identity()));
        List<ClubScheduleVote> votesInOrder =
                voteIds.stream().map(voteById::get).filter(vote -> vote != null).toList();

        return clubScheduleService.getVoteSummariesForHome(access, votesInOrder).stream()
                .collect(
                        Collectors.toMap(
                                ScheduleVoteSummaryResponse::voteId,
                                Function.identity(),
                                (left, right) -> left,
                                LinkedHashMap::new));
    }

    private Map<Long, TournamentSummaryResponse> loadTournamentSummaries(
            ClubAccessResolver.ClubAccess access,
            List<ClubBoardItem> rows,
            Set<String> enabledFeatureKeys) {
        if (!enabledFeatureKeys.contains(FEATURE_TOURNAMENT_RECORD)) {
            return Map.of();
        }

        List<Long> tournamentIds =
                rows.stream()
                        .filter(row -> CONTENT_TOURNAMENT.equals(row.getContentType()))
                        .map(ClubBoardItem::getContentId)
                        .toList();

        if (tournamentIds.isEmpty()) {
            return Map.of();
        }

        Map<Long, TournamentRecord> tournamentById =
                tournamentRecordRepository.findAllByTournamentRecordIdIn(tournamentIds).stream()
                        .filter(tournament -> !tournament.isDeleted())
                        .collect(
                                Collectors.toMap(
                                        TournamentRecord::getTournamentRecordId,
                                        Function.identity()));
        List<TournamentRecord> tournamentsInOrder =
                tournamentIds.stream().map(tournamentById::get).filter(Objects::nonNull).toList();

        return clubTournamentService
                .getTournamentSummariesForDisplay(access, tournamentsInOrder)
                .stream()
                .collect(
                        Collectors.toMap(
                                TournamentSummaryResponse::tournamentRecordId,
                                Function.identity(),
                                (left, right) -> left,
                                LinkedHashMap::new));
    }

    private ClubBoardFeedItemResponse toBoardFeedItemResponse(
            ClubBoardItem row,
            Map<Long, Integer> readCountByBoardItemId,
            Map<Long, ClubNoticeSummaryResponse> noticeById,
            Map<Long, ScheduleEventSummaryResponse> eventById,
            Map<Long, ScheduleVoteSummaryResponse> voteById,
            Map<Long, TournamentSummaryResponse> tournamentById) {
        int readCount = readCountByBoardItemId.getOrDefault(row.getBoardItemId(), 0);

        return switch (row.getContentType()) {
            case CONTENT_NOTICE -> {
                ClubNoticeSummaryResponse notice = noticeById.get(row.getContentId());

                yield notice == null
                        ? null
                        : new ClubBoardFeedItemResponse(
                                row.getBoardItemId(),
                                readCount,
                                row.getContentType(),
                                notice,
                                null,
                                null,
                                null);
            }
            case CONTENT_SCHEDULE_EVENT -> {
                ScheduleEventSummaryResponse event = eventById.get(row.getContentId());

                yield event == null
                        ? null
                        : new ClubBoardFeedItemResponse(
                                row.getBoardItemId(),
                                readCount,
                                row.getContentType(),
                                null,
                                event,
                                null,
                                null);
            }
            case CONTENT_SCHEDULE_VOTE -> {
                ScheduleVoteSummaryResponse vote = voteById.get(row.getContentId());

                yield vote == null
                        ? null
                        : new ClubBoardFeedItemResponse(
                                row.getBoardItemId(),
                                readCount,
                                row.getContentType(),
                                null,
                                null,
                                vote,
                                null);
            }
            case CONTENT_TOURNAMENT -> {
                TournamentSummaryResponse tournament = tournamentById.get(row.getContentId());

                yield tournament == null
                        ? null
                        : new ClubBoardFeedItemResponse(
                                row.getBoardItemId(),
                                readCount,
                                row.getContentType(),
                                null,
                                null,
                                null,
                                tournament);
            }
            default -> null;
        };
    }

    private String normalizeQuery(String query) {
        if (!StringUtils.hasText(query)) {
            return null;
        }

        return query.trim();
    }

    private Long normalizeCursorBoardItemId(Long cursorBoardItemId) {
        if (cursorBoardItemId == null) {
            return null;
        }

        if (cursorBoardItemId < 1) {
            throw new SemoException.ValidationException("잘못된 커서 값입니다.");
        }

        return cursorBoardItemId;
    }

    private int normalizePageSize(Integer size) {
        if (size == null || size < 1) {
            return DEFAULT_PAGE_SIZE;
        }

        return Math.min(size, MAX_PAGE_SIZE);
    }
}
