package semo.back.service.feature.club.biz;

import java.util.List;
import java.time.LocalDateTime;
import java.util.Objects;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.Club;
import semo.back.service.database.pub.entity.ClubMember;
import semo.back.service.database.pub.repository.ClubMemberPositionRepository;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.ClubJoinRequestRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, transactionManager = "pubTransactionManager")
public class ClubMembershipService {
    private final ClubRepository clubs;
    private final ClubJoinRequestRepository joinRequests;
    private final ClubMemberRepository members;
    private final ClubProfileRepository clubProfiles;
    private final ProfileUserRepository profiles;
    private final ClubMemberPositionRepository positions;

    public record Successor(Long clubMemberId, String displayName) {}

    public record Departure(
            Long clubId,
            String clubName,
            boolean owner,
            boolean canClose,
            List<Successor> successors) {}

    public record Withdraw(boolean confirmed, Long successorMemberId, boolean closeEmptyClub) {}

    public Departure getDeparture(Long clubId, String userKey) {
        Club club = requireClub(clubId);
        ClubMember member = requireMember(clubId, userKey);
        boolean owner = "OWNER".equals(member.getRoleCode());
        List<ClubMember> others = currentOthers(member);
        List<Successor> successors =
                owner
                        ? others.stream()
                                .filter(other -> "ACTIVE".equals(other.getMembershipStatus()))
                                .map(
                                        other ->
                                                new Successor(
                                                        other.getClubMemberId(),
                                                        clubProfiles
                                                                .findByClubMemberId(
                                                                        other.getClubMemberId())
                                                                .map(
                                                                        profile ->
                                                                                profile
                                                                                        .getDisplayName())
                                                                .orElse("모임 회원")))
                                .toList()
                        : List.of();

        return new Departure(clubId, club.getName(), owner, owner && others.isEmpty(), successors);
    }

    /**
     * 모임장 승계 또는 빈 모임 종료를 검증한 뒤 멤버십을 종료한다.
     *
     * 처리 규칙: 모임 다음 계정 순서로 잠그고 이미 탈퇴한 요청은 그대로 종료하며 모임장 승계 대상은 같은 모임의 다른 활성 회원만 허용한다.
     */
    @Transactional(transactionManager = "pubTransactionManager")
    public void withdraw(Long clubId, String userKey, Withdraw request) {
        if (request == null || !request.confirmed()) {
            throw new SemoException.ValidationException("모임 탈퇴 안내를 확인해주세요.");
        }

        Club club =
                clubs.findForUpdate(clubId)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "Club", "clubId", clubId));
        ClubMember member = requireMember(clubId, userKey);

        // Lock after the club, matching member administration and achievement writes.
        profiles.findForUpdateByUserKey(userKey)
                .orElseThrow(() -> new SemoException.UnauthorizedException("프로필을 다시 확인해주세요."));

        if ("WITHDRAWN".equals(member.getMembershipStatus())) {
            return;
        }

        if ("OWNER".equals(member.getRoleCode()) && club.isActive()) {
            if (request.closeEmptyClub()) {
                if (request.successorMemberId() != null || !currentOthers(member).isEmpty()) {
                    throw new SemoException.ConflictException("다른 회원이 있는 모임은 모임장을 넘긴 뒤 탈퇴해주세요.");
                }

                club.close();
                joinRequests
                        .findByClubIdAndRequestStatusOrderByCreateDateDescClubJoinRequestIdDesc(
                                clubId, "PENDING")
                        .forEach(pending -> pending.cancel(LocalDateTime.now()));
            } else {
                ClubMember successor =
                        members.findByClubMemberIdAndClubId(request.successorMemberId(), clubId)
                                .filter(
                                        other ->
                                                !Objects.equals(
                                                        other.getClubMemberId(),
                                                        member.getClubMemberId()))
                                .filter(other -> "ACTIVE".equals(other.getMembershipStatus()))
                                .orElseThrow(
                                        () ->
                                                new SemoException.ValidationException(
                                                        "다음 모임장을 선택해주세요."));

                successor.updateRoleCode("OWNER");
            }
        } else if (request.successorMemberId() != null || request.closeEmptyClub()) {
            throw new SemoException.ForbiddenException("모임장만 모임장을 넘기거나 모임을 종료할 수 있습니다.");
        }

        endMembership(member);
    }

    /**
     * 현재 멤버십의 직책 배정을 제거하고 탈퇴 상태로 전환한다.
     *
     * 처리 규칙: 역할 코드를 MEMBER로 돌리고 멤버십 상태를 WITHDRAWN으로 저장한다.
     *
     * 주의: 호출자는 모임 잠금을 보유해야 하며 개인 트로피와 공유 활동 기록은 이 메소드에서 삭제하지 않는다.
     */
    public void endMembership(ClubMember member) {
        positions.deleteByClubMemberId(member.getClubMemberId());
        member.updateRoleCode("MEMBER");
        member.updateMembershipStatus("WITHDRAWN");
    }

    private List<ClubMember> currentOthers(ClubMember member) {
        return members.findByClubIdOrderByClubMemberIdAsc(member.getClubId()).stream()
                .filter(other -> !Objects.equals(other.getClubMemberId(), member.getClubMemberId()))
                .filter(other -> !"WITHDRAWN".equals(other.getMembershipStatus()))
                .toList();
    }

    private Club requireClub(Long clubId) {
        return clubs.findById(clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "Club", "clubId", clubId));
    }

    private ClubMember requireMember(Long clubId, String userKey) {
        Long profileId =
                profiles.findByUserKey(userKey)
                        .orElseThrow(
                                () -> new SemoException.UnauthorizedException("프로필을 다시 확인해주세요."))
                        .getProfileId();

        return members.findByClubIdAndProfileId(clubId, profileId)
                .orElseThrow(() -> new SemoException.ForbiddenException("가입한 모임에서만 탈퇴할 수 있습니다."));
    }
}
