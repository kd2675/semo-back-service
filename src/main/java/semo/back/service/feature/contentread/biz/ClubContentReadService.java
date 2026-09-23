package semo.back.service.feature.contentread.biz;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.common.util.ImageFileUrlResolver;
import semo.back.service.database.pub.entity.ClubBoardItem;
import semo.back.service.database.pub.entity.ClubBoardItemRead;
import semo.back.service.database.pub.repository.BoardItemReadCountRow;
import semo.back.service.database.pub.repository.ClubBoardItemReadRepository;
import semo.back.service.database.pub.repository.ClubBoardItemRepository;
import semo.back.service.database.pub.repository.ClubMemberDisplayRow;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.contentread.vo.BoardItemReadResponse;
import semo.back.service.feature.contentread.vo.BoardItemReadStatusResponse;
import semo.back.service.feature.contentread.vo.ItemReadMemberResponse;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClubContentReadService {
    private static final DateTimeFormatter DATE_TIME_LABEL_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm", Locale.KOREAN);

    private final ClubAccessResolver clubAccessResolver;
    private final ClubBoardItemRepository clubBoardItemRepository;
    private final ClubBoardItemReadRepository clubBoardItemReadRepository;
    private final ClubProfileRepository clubProfileRepository;
    private final ImageFileUrlResolver imageFileUrlResolver;

    /**
     * 게시판 항목의 회원별 최초·최근 읽음 정보를 기록한다.
     *
     * 처리 규칙: 모임 멤버와 항목 소속을 확인하고 기존 읽음 행을 갱신하여 반복 열람을 별도 독자로 집계하지 않는다.
     */
    @Transactional(transactionManager = "pubTransactionManager")
    public BoardItemReadResponse recordBoardItemRead(
            Long clubId, Long boardItemId, String userKey) {
        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        ClubBoardItem boardItem = requireBoardItem(clubId, boardItemId);
        LocalDateTime now = LocalDateTime.now();
        ClubBoardItemRead read =
                clubBoardItemReadRepository
                        .findByBoardItemIdAndClubProfileId(
                                boardItem.getBoardItemId(), access.clubProfile().getClubProfileId())
                        .orElseGet(
                                () ->
                                        ClubBoardItemRead.builder()
                                                .boardItemId(boardItem.getBoardItemId())
                                                .clubProfileId(
                                                        access.clubProfile().getClubProfileId())
                                                .firstReadAt(now)
                                                .lastReadAt(now)
                                                .build());

        read.markRead(now);
        clubBoardItemReadRepository.save(read);

        return new BoardItemReadResponse(
                boardItem.getBoardItemId(),
                Math.toIntExact(
                        clubBoardItemReadRepository.countByBoardItemId(
                                boardItem.getBoardItemId())));
    }

    public Map<Long, Integer> getBoardReadCounts(List<Long> boardItemIds) {
        if (boardItemIds == null || boardItemIds.isEmpty()) {
            return Map.of();
        }

        Map<Long, Integer> counts = new LinkedHashMap<>();

        for (BoardItemReadCountRow row :
                clubBoardItemReadRepository.findReadCountsByBoardItemIdIn(boardItemIds)) {
            counts.put(row.boardItemId(), Math.toIntExact(row.readCount()));
        }

        return counts;
    }

    public BoardItemReadStatusResponse getBoardItemReadStatus(
            Long clubId, Long boardItemId, String userKey) {
        clubAccessResolver.requireActiveMember(clubId, userKey);

        ClubBoardItem boardItem = requireBoardItem(clubId, boardItemId);
        List<ClubAccessResolver.ClubMemberSnapshot> activeMembers =
                clubAccessResolver.getActiveMemberSnapshots(clubId);
        List<ClubBoardItemRead> reads =
                clubBoardItemReadRepository
                        .findAllByBoardItemIdOrderByLastReadAtDescClubBoardItemReadIdDesc(
                                boardItem.getBoardItemId());
        Map<Long, ClubMemberDisplayRow> membersByProfileId =
                reads.isEmpty()
                        ? Map.of()
                        : clubProfileRepository
                                .findMemberDisplays(
                                        clubId,
                                        reads.stream()
                                                .map(ClubBoardItemRead::getClubProfileId)
                                                .toList())
                                .stream()
                                .collect(
                                        Collectors.toMap(
                                                ClubMemberDisplayRow::clubProfileId,
                                                Function.identity()));
        List<ItemReadMemberResponse> readers =
                reads.stream()
                        .map(
                                read ->
                                        toMemberResponse(
                                                read.getClubProfileId(),
                                                read.getLastReadAt(),
                                                membersByProfileId.get(read.getClubProfileId())))
                        .toList();
        int readCount = readers.size();
        int activeMemberCount = activeMembers.size();
        var readProfileIds =
                reads.stream().map(ClubBoardItemRead::getClubProfileId).collect(Collectors.toSet());
        long activeReadCount =
                activeMembers.stream()
                        .filter(
                                member ->
                                        readProfileIds.contains(
                                                member.clubProfile().getClubProfileId()))
                        .count();

        return new BoardItemReadStatusResponse(
                boardItem.getBoardItemId(),
                readCount,
                activeMemberCount,
                Math.max(activeMemberCount - Math.toIntExact(activeReadCount), 0),
                readers);
    }

    private ClubBoardItem requireBoardItem(Long clubId, Long boardItemId) {
        return clubBoardItemRepository
                .findById(boardItemId)
                .filter(item -> item.getClubId().equals(clubId))
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "ClubBoardItem", "boardItemId", boardItemId));
    }

    private ItemReadMemberResponse toMemberResponse(
            Long clubProfileId, LocalDateTime lastReadAt, ClubMemberDisplayRow snapshot) {
        return new ItemReadMemberResponse(
                clubProfileId,
                snapshot == null ? "보존된 회원" : snapshot.displayName(),
                imageFileUrlResolver.resolveImageUrl(
                        snapshot == null ? null : snapshot.avatarFileName()),
                imageFileUrlResolver.resolveThumbnailUrl(
                        snapshot == null ? null : snapshot.avatarFileName()),
                snapshot == null ? "MEMBER" : snapshot.roleCode(),
                lastReadAt.format(DATE_TIME_LABEL_FORMATTER),
                snapshot == null ? "UNKNOWN" : snapshot.membershipStatus());
    }
}
