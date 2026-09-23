package semo.back.service.feature.position.biz;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.club.biz.ClubAdminMemberService;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.position.vo.ClubPositionAssignmentRequest;
import semo.back.service.feature.position.vo.ClubPositionAssignmentPreviewResponse;
import semo.back.service.feature.position.vo.ClubPositionAssignmentPreviewResponse.MemberChange;
import semo.back.service.feature.position.vo.ClubPositionSummaryResponse;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubPositionAssignmentService {
    private final ClubRepository clubRepository;
    private final ClubMemberRepository clubMemberRepository;
    private final ClubAccessResolver clubAccessResolver;
    private final ClubAdminMemberService clubAdminMemberService;
    private final ClubPositionService clubPositionService;

    /**
     * 여러 회원의 직책 변경과 권한 증감을 저장 없이 미리 계산한다.
     *
     * 처리 규칙: 현재 회원·직책 상태로 변경 계획과 revision을 만들며 직책 배정이나 접근 등급은 변경하지 않는다.
     */
    public ClubPositionAssignmentPreviewResponse preview(
            Long clubId, String userKey, ClubPositionAssignmentRequest request) {
        return plan(clubId, userKey, request).preview();
    }

    /**
     * 확인한 직책 변경 계획을 모임 잠금 아래 일괄 적용한다.
     *
     * 처리 규칙: 잠금 획득 후 계획을 다시 계산하고 revision이 같을 때만 모든 회원의 배정을 같은 트랜잭션에서 변경한다.
     *
     * 주의: 미리보기 이후 권한·회원 상태가 바뀌었다면 충돌로 중단하고 다시 확인받아야 한다.
     */
    @Transactional(transactionManager = "pubTransactionManager")
    @RecordClubActivity(subject = "직책관리")
    public ClubPositionAssignmentPreviewResponse apply(
            Long clubId, String userKey, ClubPositionAssignmentRequest request) {
        clubRepository
                .findForUpdate(clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "Club", "clubId", clubId));

        var access = clubAccessResolver.requireAdmin(clubId, userKey);
        Plan plan = plan(clubId, userKey, request);

        if (!plan.preview().revision().equals(request.revision())) {
            throw new SemoException.ConflictException("직책이나 멤버 상태가 변경되었습니다. 변경 내용을 다시 확인해주세요.");
        }

        for (MemberPlan member : plan.members()) {
            var target =
                    clubMemberRepository
                            .findByClubMemberIdAndClubId(member.memberId(), clubId)
                            .orElseThrow(
                                    () ->
                                            new SemoException.ResourceNotFoundException(
                                                    "ClubMember",
                                                    "clubMemberId",
                                                    member.memberId()));

            clubPositionService.replaceMemberPositions(access, target, member.nextPositionIds());
        }

        String details =
                plan.preview().members().size()
                        + "명의 직책 배정 변경: "
                        + plan.preview().members().stream()
                                .map(
                                        member ->
                                                member.displayName()
                                                        + " (추가: "
                                                        + String.join(", ", member.addedPositions())
                                                        + "; 해제: "
                                                        + String.join(
                                                                ", ", member.removedPositions())
                                                        + ")")
                                .collect(Collectors.joining(", "));

        ClubActivityContextHolder.setDetails(
                details.length() > 490 ? details.substring(0, 490) + "…" : details,
                "선택한 멤버의 직책 변경에 실패했습니다.");

        return plan.preview();
    }

    /**
     * 직책 추가·해제 요청을 검증하고 변경 전후 권한과 검증용 revision을 만든다.
     *
     * 처리 규칙: 변경 대상뿐 아니라 유지되는 직책의 버전·권한도 revision에 포함해 오래된 미리보기를 감지한다.
     */
    private Plan plan(Long clubId, String userKey, ClubPositionAssignmentRequest request) {
        var roster = clubAdminMemberService.getAdminMembers(clubId, userKey);
        var catalog = clubPositionService.getRoleManagement(clubId, userKey);

        if (request == null
                || request.changes() == null
                || request.changes().isEmpty()
                || request.changes().size() > 50
                || request.changes().stream()
                        .anyMatch(
                                change ->
                                        change == null
                                                || change.clubMemberId() == null
                                                || change.clubMemberId() <= 0)) {
            throw new SemoException.ValidationException("한 번에 1~50명의 직책을 변경할 수 있습니다.");
        }

        Map<Long, ClubPositionSummaryResponse> positions =
                roster.availablePositions().stream()
                        .collect(
                                Collectors.toMap(
                                        ClubPositionSummaryResponse::clubPositionId,
                                        Function.identity()));
        Map<String, String> labels =
                catalog.permissionGroups().stream()
                        .flatMap(
                                group ->
                                        group.permissions().stream()
                                                .map(
                                                        permission ->
                                                                Map.entry(
                                                                        permission.permissionKey(),
                                                                        group.displayName()
                                                                                + " · "
                                                                                + permission
                                                                                        .displayName())))
                        .collect(
                                Collectors.toMap(
                                        Map.Entry::getKey,
                                        Map.Entry::getValue,
                                        (left, right) -> left));
        var members =
                roster.members().stream()
                        .collect(
                                Collectors.toMap(
                                        member -> member.clubMemberId(), Function.identity()));
        List<MemberPlan> plans = new ArrayList<>();
        List<MemberChange> previews = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        StringBuilder revision = new StringBuilder().append(clubId).append('|');

        for (var change :
                request.changes().stream()
                        .sorted(
                                java.util.Comparator.comparing(
                                        ClubPositionAssignmentRequest.Change::clubMemberId))
                        .toList()) {
            if (!seen.add(change.clubMemberId())) {
                throw new SemoException.ValidationException("같은 멤버를 중복 선택할 수 없습니다.");
            }

            var member = members.get(change.clubMemberId());

            if (member == null || !member.canAssignPositions()) {
                throw new SemoException.ForbiddenException("현재 모임에서 직책을 배정할 수 있는 활성 멤버만 선택해주세요.");
            }

            Set<Long> added = ids(change.addPositionIds());
            Set<Long> removed = ids(change.removePositionIds());

            if (added.isEmpty() && removed.isEmpty()
                    || added.stream().anyMatch(removed::contains)) {
                throw new SemoException.ValidationException("추가할 직책과 해제할 직책을 구분해주세요.");
            }

            Set<Long> touched = new TreeSet<>(added);

            touched.addAll(removed);

            if (!positions.keySet().containsAll(touched)) {
                throw new SemoException.ValidationException("현재 모임의 사용 중인 직책만 선택해주세요.");
            }

            Set<Long> before =
                    member.positions().stream()
                            .map(ClubPositionSummaryResponse::clubPositionId)
                            .collect(Collectors.toCollection(TreeSet::new));
            Set<Long> after = new TreeSet<>(before);

            after.addAll(added);
            after.removeAll(removed);

            boolean fullAdmin = Set.of("OWNER", "ADMIN").contains(member.roleCode());
            Set<String> beforeKeys =
                    fullAdmin
                            ? new TreeSet<>(labels.keySet())
                            : permissions(before, positions, labels.keySet());
            Set<String> afterKeys =
                    fullAdmin
                            ? new TreeSet<>(labels.keySet())
                            : permissions(after, positions, labels.keySet());

            previews.add(
                    new MemberChange(
                            member.clubMemberId(),
                            member.displayName(),
                            fullAdmin,
                            names(difference(after, before), positions),
                            names(difference(before, after), positions),
                            names(after, positions),
                            descriptions(difference(afterKeys, beforeKeys), labels),
                            descriptions(difference(beforeKeys, afterKeys), labels),
                            descriptions(
                                    afterKeys.stream()
                                            .filter(beforeKeys::contains)
                                            .collect(Collectors.toCollection(TreeSet::new)),
                                    labels)));
            plans.add(new MemberPlan(member.clubMemberId(), List.copyOf(after)));

            // 유지할 직책의 정책까지 비교해야 오래된 미리보기가 의도치 않은 권한 변경으로 이어지지 않는다.
            Set<Long> relevant = new TreeSet<>(before);

            relevant.addAll(touched);
            revision.append(member.clubMemberId())
                    .append(member.roleCode())
                    .append(member.membershipStatus());

            for (Long id : relevant) {
                var position = positions.get(id);

                revision.append('|')
                        .append(id)
                        .append(':')
                        .append(position.version())
                        .append(':')
                        .append(new TreeSet<>(position.permissionKeys()));
            }

            revision.append(before).append(after).append(beforeKeys).append(afterKeys);
        }

        revision.append(previews);

        return new Plan(
                new ClubPositionAssignmentPreviewResponse(
                        hash(revision.toString()), List.copyOf(previews)),
                List.copyOf(plans));
    }

    private Set<Long> ids(List<Long> values) {
        if (values == null
                || values.size() > 50
                || values.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new SemoException.ValidationException("올바른 직책을 선택해주세요.");
        }

        return new TreeSet<>(values);
    }

    private Set<String> permissions(
            Set<Long> ids,
            Map<Long, ClubPositionSummaryResponse> positions,
            Set<String> availableKeys) {
        return ids.stream()
                .map(positions::get)
                .filter(java.util.Objects::nonNull)
                .flatMap(position -> position.permissionKeys().stream())
                .filter(availableKeys::contains)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private <T extends Comparable<? super T>> Set<T> difference(Set<T> left, Set<T> right) {
        return left.stream()
                .filter(value -> !right.contains(value))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private List<String> names(Set<Long> ids, Map<Long, ClubPositionSummaryResponse> positions) {
        return ids.stream().map(id -> positions.get(id).displayName()).toList();
    }

    private List<String> descriptions(Set<String> keys, Map<String, String> labels) {
        return keys.stream().map(labels::get).toList();
    }

    private String hash(String value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime", exception);
        }
    }

    private record MemberPlan(Long memberId, List<Long> nextPositionIds) {}

    private record Plan(ClubPositionAssignmentPreviewResponse preview, List<MemberPlan> members) {}
}
