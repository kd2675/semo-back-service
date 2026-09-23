package semo.back.service.feature.mentoring.biz;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.feature.profile.biz.RecordPersonalAchievements;
import semo.back.service.feature.profile.biz.PersonalAchievementCatalog.Metric;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.mentoring.vo.MentoringContracts.*;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubMentoringService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Set<String> LIVE = Set.of("PROPOSED", "ACTIVE");

    private final ClubRepository clubs;
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final MentoringProgramRepository programs;
    private final MentoringEnrollmentRepository enrollments;
    private final MentoringMatchRepository matches;
    private final MentoringEventRepository events;
    private final MentoringOperationRepository operations;
    private final ClubNotificationPublisher notifications;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager entityManager;

    public Home getHome(
            Long clubId,
            String userKey,
            boolean admin,
            int page,
            String query,
            String status,
            boolean myOnly,
            Long programId) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        PageRequest paging = page(page);
        String search = text(query, 100, false).toLowerCase(Locale.ROOT),
                filter = text(status, 20, true).toUpperCase(Locale.ROOT);

        if (!Set.of("ALL", "OPEN", "CLOSED").contains(filter)) {
            throw validation("프로그램 상태 필터를 확인해주세요.");
        }

        List<MentoringProgram> rows;
        boolean hasMore;

        if (programId != null) {
            rows = List.of(program(clubId, programId));
            hasMore = false;
        } else {
            var feed = programs.findFeed(clubId, id(access), filter, search, myOnly, paging);

            rows = feed.getContent();
            hasMore = feed.hasNext();
        }

        LocalDate today = today();
        var states =
                states(
                        rows.stream().map(MentoringProgram::getMentoringProgramId).toList(),
                        id(access));
        long waiting = enrollments.countWaiting(clubId, admin ? null : id(access)),
                overdue = admin ? matches.countOverdue(clubId, today) : 0;
        long pending =
                waiting
                        + overdue
                        + (admin
                                ? 0
                                : matches.countPendingResponse(clubId, id(access), today)
                                        + matches.countActive(clubId, id(access)));

        return new Home(
                clubId,
                access.club().getName(),
                rights.view(),
                rights.manage(),
                today,
                rows.stream()
                        .map(row -> toProgram(row, rights, states.get(row.getMentoringProgramId())))
                        .toList(),
                hasMore,
                pending,
                overdue,
                waiting);
    }

    public Detail getDetail(
            Long clubId,
            Long programId,
            String userKey,
            boolean admin,
            int enrollmentPage,
            int matchPage,
            int eventPage,
            Long matchId) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        MentoringProgram program = program(clubId, programId);
        Long scope = rights.view() ? null : id(access);
        var enrollmentRows = enrollments.findVisible(programId, scope, page(enrollmentPage));

        page(matchPage);

        List<MentoringMatch> matchRows;
        boolean hasMoreMatches;

        if (matchId == null) {
            var feed = matches.findVisible(programId, scope, page(matchPage));

            matchRows = feed.getContent();
            hasMoreMatches = feed.hasNext();
        } else {
            MentoringMatch match = match(clubId, programId, matchId);

            visible(match, access, rights);
            matchRows = List.of(match);
            hasMoreMatches = false;
        }

        var eventRows = events.findVisible(programId, scope, page(eventPage));
        Set<Long> active =
                activeProfiles(
                        clubId,
                        Stream.concat(
                                        enrollmentRows.stream()
                                                .map(MentoringEnrollment::getClubProfileId),
                                        matchRows.stream()
                                                .flatMap(
                                                        row ->
                                                                Stream.of(
                                                                        row
                                                                                .getMentorClubProfileId(),
                                                                        row
                                                                                .getMenteeClubProfileId())))
                                .toList());
        var liveCounts =
                liveCounts(
                        enrollmentRows.stream()
                                .map(MentoringEnrollment::getMentoringEnrollmentId)
                                .toList());
        LocalDate today = today();

        return new Detail(
                toProgram(program, rights, states(List.of(programId), id(access)).get(programId)),
                enrollmentRows.stream()
                        .map(
                                row ->
                                        toEnrollment(
                                                row,
                                                program,
                                                access,
                                                rights,
                                                active,
                                                liveCounts.getOrDefault(
                                                        row.getMentoringEnrollmentId(), 0L)))
                        .toList(),
                matchRows.stream().map(row -> toMatch(row, access, rights, active, today)).toList(),
                eventRows.stream().map(row -> toEvent(row, access, rights.view())).toList(),
                enrollmentRows.hasNext(),
                hasMoreMatches,
                eventRows.hasNext(),
                enrollmentPage,
                matchPage,
                eventPage,
                rights.view(),
                rights.manage(),
                today);
    }

    public Selection getCandidates(
            Long clubId, Long programId, String userKey, int mentorPage, int menteePage) {
        ClubAccess access = access(clubId, userKey);
        Access rights = rights(access);

        requireView(rights);

        MentoringProgram program = program(clubId, programId);
        PageRequest mentorPaging = page(mentorPage), menteePaging = page(menteePage);

        if (!"OPEN".equals(program.getStatusCode())) {
            return new Selection(List.of(), List.of(), false, false, mentorPage, menteePage);
        }

        var mentors =
                enrollments.findCandidates(
                        programId, "MENTOR", program.getMentorCapacity(), mentorPaging);
        var mentees = enrollments.findCandidates(programId, "MENTEE", 1, menteePaging);
        var all = Stream.concat(mentors.stream(), mentees.stream()).toList();
        var liveCounts =
                liveCounts(
                        all.stream().map(MentoringEnrollment::getMentoringEnrollmentId).toList());
        Set<Long> active =
                activeProfiles(
                        clubId, all.stream().map(MentoringEnrollment::getClubProfileId).toList());

        return new Selection(
                mentors.stream()
                        .map(
                                row ->
                                        toEnrollment(
                                                row,
                                                program,
                                                access,
                                                rights,
                                                active,
                                                liveCounts.getOrDefault(
                                                        row.getMentoringEnrollmentId(), 0L)))
                        .toList(),
                mentees.stream()
                        .map(
                                row ->
                                        toEnrollment(
                                                row,
                                                program,
                                                access,
                                                rights,
                                                active,
                                                liveCounts.getOrDefault(
                                                        row.getMentoringEnrollmentId(), 0L)))
                        .toList(),
                mentors.hasNext(),
                mentees.hasNext(),
                mentorPage,
                menteePage);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "멘토링 프로그램")
    @RecordPersonalAchievements(value = {Metric.MENTORS, Metric.MENTEES})
    public Program saveProgram(Long clubId, Long programId, String userKey, ProgramRequest body) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        requireManage(rights);
        if (body == null) {
            throw validation("프로그램 정보를 입력해주세요.");
        }

        MentoringProgram program =
                programId == null
                        ? MentoringProgram.builder().clubId(clubId).statusCode("OPEN").build()
                        : program(clubId, programId);

        if (programId == null) {
            if (body.expectedVersion() != null) {
                throw validation("새 프로그램에는 이전 버전을 입력하지 않습니다.");
            }
        } else {
            version(body.expectedVersion(), program.getVersion());

            requireOpen(program);
            if (enrollments.existsByMentoringProgramId(programId)) {
                throw conflict("참여 등록 이력이 있는 프로그램은 수정할 수 없습니다. 새 프로그램으로 안내해주세요.");
            }
        }

        String title = text(body.title(), 120, true),
                description = text(body.description(), 2000, true);

        if (body.pairCapacity() == null
                || body.pairCapacity() < 1
                || body.pairCapacity() > 100
                || body.mentorCapacity() == null
                || body.mentorCapacity() < 1
                || body.mentorCapacity() > 10
                || body.mentorCapacity() > body.pairCapacity()) {
            throw validation("프로그램은 1~100쌍, 멘토당 1~10쌍이며 멘토 정원은 전체 정원 이하여야 합니다.");
        }

        program.update(title, description, body.pairCapacity(), body.mentorCapacity());
        programs.saveAndFlush(program);
        saveEvent(
                program,
                access,
                null,
                null,
                programId == null ? "CREATE" : "UPDATE",
                "",
                "OPEN",
                "프로그램 정보를 저장했습니다.");
        activity();

        return toProgram(
                program,
                rights,
                states(List.of(program.getMentoringProgramId()), id(access))
                        .get(program.getMentoringProgramId()));
    }

    /**
     * 멘토·멘티 등록과 관계 제안·수락·종결을 처리한다.
     *
     * 처리 규칙: 행위 권한과 재시도 키·버전을 확인하고 관계 수락 시 기한·양측 자격을 재검증하며 결과를 이력으로 저장한다.
     *
     * 주의: 진행 중인 관계가 남아 있으면 등록 철회나 프로그램 종료를 허용하지 않는다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "멘토링 처리")
    @RecordPersonalAchievements(value = {Metric.MENTORS, Metric.MENTEES})
    public Event command(
            Long clubId, Long programId, String userKey, EventRequest body, boolean admin) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        if (admin) {
            requireView(rights);
        }

        if (body == null) {
            throw validation("처리 내용을 입력해주세요.");
        }

        Action action = action(body.actionCode());
        String note = text(body.note(), 1000, true), key = key(body.operationKey());

        target(action, body);
        nonnegative(body.expectedVersion());

        MentoringProgram program = program(clubId, programId);
        MentoringEnrollment enrollment =
                body.enrollmentId() == null
                        ? null
                        : enrollment(clubId, programId, body.enrollmentId());
        MentoringEnrollment mentor =
                body.mentorEnrollmentId() == null
                        ? null
                        : enrollment(clubId, programId, body.mentorEnrollmentId());
        MentoringEnrollment mentee =
                body.menteeEnrollmentId() == null
                        ? null
                        : enrollment(clubId, programId, body.menteeEnrollmentId());
        MentoringMatch match =
                body.matchId() == null ? null : match(clubId, programId, body.matchId());

        for (MentoringEnrollment row :
                Stream.of(enrollment, mentor, mentee).filter(Objects::nonNull).toList()) {
            visible(row, access, rights);
        }

        if (match != null) {
            visible(match, access, rights);
        }

        authorize(action, enrollment, match, access, rights);

        String hash =
                hash(
                        id(access),
                        action.name(),
                        programId,
                        body.expectedVersion(),
                        body.enrollmentId(),
                        body.mentorEnrollmentId(),
                        body.menteeEnrollmentId(),
                        body.matchId(),
                        note);
        MentoringOperation previous =
                operations.findByClubIdAndOperationKey(clubId, key).orElse(null);

        if (previous != null) {
            if (!hash.equals(previous.getPayloadHash())) {
                throw conflict("이 작업 번호는 다른 내용 또는 행위자가 이미 사용했습니다.");
            }

            return toEvent(
                    events.findById(previous.getMentoringEventId()).orElseThrow(), access, true);
        }

        version(body.expectedVersion(), program.getVersion());

        requireOpen(program);

        program.advanceVersion();

        String
                before =
                        match != null
                                ? match.getStatusCode()
                                : enrollment != null
                                        ? enrollment.getStatusCode()
                                        : program.getStatusCode(),
                after;

        switch (action) {
            case ENROLL_MENTOR, ENROLL_MENTEE -> {
                if (enrollments.existsByMentoringProgramIdAndClubProfileIdAndStatusCode(
                        programId, id(access), "ENROLLED")) {
                    throw conflict("이 프로그램에 이미 역할을 등록했습니다. 관계를 종결하고 등록을 철회한 뒤 다시 선택해주세요.");
                }

                enrollment =
                        enrollments.saveAndFlush(
                                MentoringEnrollment.builder()
                                        .clubId(clubId)
                                        .mentoringProgramId(programId)
                                        .clubProfileId(id(access))
                                        .memberName(name(access))
                                        .roleCode(
                                                action == Action.ENROLL_MENTOR
                                                        ? "MENTOR"
                                                        : "MENTEE")
                                        .note(note)
                                        .statusCode("ENROLLED")
                                        .build());
                before = "";
                after = "ENROLLED";
            }
            case WITHDRAW -> {
                requireState(enrollment.getStatusCode(), Set.of("ENROLLED"));
                if (matches.countLiveEnrollment(enrollment.getMentoringEnrollmentId(), null) > 0) {
                    throw conflict("제안 또는 진행 중인 관계를 먼저 종결해주세요.");
                }

                enrollment.withdraw();
                after = "WITHDRAWN";
            }
            case PROPOSE_MATCH -> {
                if (!"MENTOR".equals(mentor.getRoleCode())
                        || !"MENTEE".equals(mentee.getRoleCode())
                        || mentor.getClubProfileId().equals(mentee.getClubProfileId())) {
                    throw validation("서로 다른 회원의 멘토·멘티 등록을 선택해주세요.");
                }

                eligible(program, mentor, mentee, null);
                match =
                        matches.saveAndFlush(
                                MentoringMatch.builder()
                                        .clubId(clubId)
                                        .mentoringProgramId(programId)
                                        .mentorEnrollmentId(mentor.getMentoringEnrollmentId())
                                        .menteeEnrollmentId(mentee.getMentoringEnrollmentId())
                                        .mentorClubProfileId(mentor.getClubProfileId())
                                        .menteeClubProfileId(mentee.getClubProfileId())
                                        .mentorName(mentor.getMemberName())
                                        .menteeName(mentee.getMemberName())
                                        .note(note)
                                        .statusCode("PROPOSED")
                                        .responseDueDate(today().plusDays(7))
                                        .build());
                before = "";
                after = "PROPOSED";
            }
            case ACCEPT_MATCH -> {
                requireState(match.getStatusCode(), Set.of("PROPOSED"));
                if (today().isAfter(match.getResponseDueDate())) {
                    throw conflict("응답 기한이 지났습니다. 운영자에게 만료 처리를 요청하거나 제안을 거절해주세요.");
                }

                boolean isMentor = id(access).equals(match.getMentorClubProfileId());

                if (isMentor ? match.isMentorAccepted() : match.isMenteeAccepted()) {
                    throw conflict("이미 수락한 제안입니다. 상대방의 응답을 기다려주세요.");
                }

                eligible(
                        program,
                        enrollment(clubId, programId, match.getMentorEnrollmentId()),
                        enrollment(clubId, programId, match.getMenteeEnrollmentId()),
                        match.getMentoringMatchId());
                match.accept(isMentor);
                after = match.getStatusCode();
            }
            case DECLINE_MATCH, CANCEL_MATCH, EXPIRE_MATCH -> {
                requireState(match.getStatusCode(), Set.of("PROPOSED"));
                if (action == Action.EXPIRE_MATCH && !today().isAfter(match.getResponseDueDate())) {
                    throw conflict("응답 기한 다음 날부터 만료 처리할 수 있습니다.");
                }

                after =
                        switch (action) {
                            case DECLINE_MATCH -> "DECLINED";
                            case CANCEL_MATCH -> "CANCELLED";
                            default -> "EXPIRED";
                        };
                match.close(after);
            }
            case END_MATCH -> {
                requireState(match.getStatusCode(), Set.of("ACTIVE"));

                after = "ENDED";
                match.close(after);
            }
            case CLOSE_PROGRAM -> {
                if (matches.countLiveProgram(programId, null) > 0) {
                    throw conflict("제안 또는 진행 중인 관계를 모두 종결한 뒤 프로그램을 닫아주세요.");
                }

                List<MentoringEnrollment> rows;

                while (!(rows = enrollments.findEnrolled(programId, PageRequest.of(0, 30)))
                        .isEmpty()) {
                    for (MentoringEnrollment row : rows) {
                        row.withdraw();

                        notifyEvent(
                                saveEvent(
                                        program,
                                        access,
                                        row,
                                        null,
                                        "WITHDRAW",
                                        "ENROLLED",
                                        "WITHDRAWN",
                                        note));
                    }
                }

                program.close();
                after = "CLOSED";
            }
            default -> throw validation("지원하지 않는 멘토링 처리입니다.");
        }

        MentoringEvent event =
                saveEvent(program, access, enrollment, match, action.name(), before, after, note);

        operations.saveAndFlush(
                MentoringOperation.builder()
                        .clubId(clubId)
                        .operationKey(key)
                        .payloadHash(hash)
                        .actorClubProfileId(id(access))
                        .mentoringEventId(event.getMentoringEventId())
                        .build());

        notifyEvent(event);

        activity();

        return toEvent(event, access, true);
    }

    private void eligible(
            MentoringProgram program,
            MentoringEnrollment mentor,
            MentoringEnrollment mentee,
            Long exceptMatch) {
        requireState(mentor.getStatusCode(), Set.of("ENROLLED"));
        requireState(mentee.getStatusCode(), Set.of("ENROLLED"));

        Set<Long> active =
                activeProfiles(
                        program.getClubId(),
                        List.of(mentor.getClubProfileId(), mentee.getClubProfileId()));

        if (!active.contains(mentor.getClubProfileId())
                || !active.contains(mentee.getClubProfileId())) {
            throw conflict("현재 활동 중인 회원의 참여 등록만 제안·수락할 수 있습니다.");
        }
        if (matches.countLiveProgram(program.getMentoringProgramId(), exceptMatch)
                >= program.getPairCapacity()) {
            throw conflict("프로그램 정원이 모두 예약되어 있습니다.");
        }
        if (matches.countLiveEnrollment(mentor.getMentoringEnrollmentId(), exceptMatch)
                >= program.getMentorCapacity()) {
            throw conflict("멘토의 관계 정원이 모두 예약되어 있습니다.");
        }
        if (matches.countLiveEnrollment(mentee.getMentoringEnrollmentId(), exceptMatch) >= 1) {
            throw conflict("멘티에게 이미 제안 또는 진행 중인 관계가 있습니다.");
        }
    }

    private void authorize(
            Action action,
            MentoringEnrollment enrollment,
            MentoringMatch match,
            ClubAccess access,
            Access rights) {
        switch (action) {
            case PROPOSE_MATCH, CANCEL_MATCH, EXPIRE_MATCH, CLOSE_PROGRAM -> requireManage(rights);
            case WITHDRAW -> {
                if (!id(access).equals(enrollment.getClubProfileId()) && !rights.manage()) {
                    throw forbidden("본인의 참여 등록만 철회할 수 있습니다.");
                }
            }
            case ACCEPT_MATCH, DECLINE_MATCH -> {
                if (!party(match, access)) {
                    throw forbidden("이 관계의 멘토 또는 멘티만 응답할 수 있습니다.");
                }
            }
            case END_MATCH -> {
                if (!party(match, access) && !rights.manage()) {
                    throw forbidden("이 관계의 참여자 또는 운영 담당자만 종료할 수 있습니다.");
                }
            }
            default -> {}
        }
    }

    private MentoringEvent saveEvent(
            MentoringProgram program,
            ClubAccess actor,
            MentoringEnrollment enrollment,
            MentoringMatch match,
            String action,
            String before,
            String after,
            String note) {
        MentoringEvent event =
                events.saveAndFlush(
                        MentoringEvent.builder()
                                .clubId(program.getClubId())
                                .mentoringProgramId(program.getMentoringProgramId())
                                .mentoringEnrollmentId(
                                        enrollment == null
                                                ? null
                                                : enrollment.getMentoringEnrollmentId())
                                .mentoringMatchId(
                                        match == null ? null : match.getMentoringMatchId())
                                .actionCode(action)
                                .fromStatusCode(before)
                                .toStatusCode(after)
                                .note(note)
                                .actorClubProfileId(id(actor))
                                .actorName(name(actor))
                                .enrollmentClubProfileId(
                                        enrollment == null ? null : enrollment.getClubProfileId())
                                .mentorClubProfileId(
                                        match == null ? null : match.getMentorClubProfileId())
                                .menteeClubProfileId(
                                        match == null ? null : match.getMenteeClubProfileId())
                                .mentorName(
                                        match != null
                                                ? match.getMentorName()
                                                : enrollment != null
                                                                && "MENTOR"
                                                                        .equals(
                                                                                enrollment
                                                                                        .getRoleCode())
                                                        ? enrollment.getMemberName()
                                                        : "")
                                .menteeName(
                                        match != null
                                                ? match.getMenteeName()
                                                : enrollment != null
                                                                && "MENTEE"
                                                                        .equals(
                                                                                enrollment
                                                                                        .getRoleCode())
                                                        ? enrollment.getMemberName()
                                                        : "")
                                .version(program.getVersion())
                                .build());

        entityManager.detach(event);

        return events.findById(event.getMentoringEventId()).orElseThrow();
    }

    private record ProgramState(long live, boolean history, boolean mine, boolean ownEnrolled) {}

    private Map<Long, ProgramState> states(List<Long> programIds, Long profileId) {
        if (programIds.isEmpty()) {
            return Map.of();
        }

        var enrollmentCounts =
                enrollments.countForPrograms(programIds, profileId).stream()
                        .collect(
                                Collectors.toMap(
                                        MentoringEnrollmentRepository.ProgramCounts::getProgramId,
                                        row -> row));
        var matchCounts =
                matches.countForPrograms(programIds).stream()
                        .collect(
                                Collectors.toMap(
                                        MentoringMatchRepository.ProgramCounts::getProgramId,
                                        MentoringMatchRepository.ProgramCounts::getLiveCount));

        return programIds.stream()
                .collect(
                        Collectors.toMap(
                                value -> value,
                                value -> {
                                    var row = enrollmentCounts.get(value);

                                    return new ProgramState(
                                            matchCounts.getOrDefault(value, 0L),
                                            row != null && row.getHistoryCount() > 0,
                                            row != null && row.getOwnHistoryCount() > 0,
                                            row != null && row.getOwnEnrolledCount() > 0);
                                }));
    }

    private Map<Long, Long> liveCounts(List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }

        Map<Long, Long> counts = new HashMap<>();

        Stream.concat(matches.countForMentors(ids).stream(), matches.countForMentees(ids).stream())
                .forEach(row -> counts.merge(row.getEnrollmentId(), row.getLiveCount(), Long::sum));

        return counts;
    }

    private Set<Long> activeProfiles(Long clubId, List<Long> ids) {
        return ids.isEmpty()
                ? Set.of()
                : Set.copyOf(
                        enrollments.findActiveProfiles(clubId, ids.stream().distinct().toList()));
    }

    private Program toProgram(MentoringProgram row, Access rights, ProgramState state) {
        List<String> actions = new ArrayList<>();

        if ("OPEN".equals(row.getStatusCode())) {
            if (rights.manage() && !state.history()) {
                actions.add("UPDATE");
            }

            if (!state.ownEnrolled()) {
                actions.add("ENROLL_MENTOR");
                actions.add("ENROLL_MENTEE");
            }

            if (rights.manage() && state.live() < row.getPairCapacity()) {
                actions.add("PROPOSE_MATCH");
            }

            if (rights.manage() && state.live() == 0) {
                actions.add("CLOSE_PROGRAM");
            }
        }

        return new Program(
                row.getMentoringProgramId(),
                row.getTitle(),
                row.getDescription(),
                row.getPairCapacity(),
                row.getMentorCapacity(),
                state.live(),
                Math.max(0, row.getPairCapacity() - state.live()),
                row.getStatusCode(),
                row.getVersion(),
                state.mine(),
                actions);
    }

    private Enrollment toEnrollment(
            MentoringEnrollment row,
            MentoringProgram program,
            ClubAccess access,
            Access rights,
            Set<Long> active,
            long live) {
        boolean mine = id(access).equals(row.getClubProfileId()),
                memberActive = active.contains(row.getClubProfileId()),
                enrolled = "ENROLLED".equals(row.getStatusCode()),
                open = "OPEN".equals(program.getStatusCode());
        List<String> actions =
                open && enrolled && live == 0 && (mine || rights.manage())
                        ? List.of("WITHDRAW")
                        : List.of();
        long available =
                open && enrolled && memberActive
                        ? Math.max(
                                0,
                                ("MENTOR".equals(row.getRoleCode())
                                                ? program.getMentorCapacity()
                                                : 1)
                                        - live)
                        : 0;

        return new Enrollment(
                row.getMentoringEnrollmentId(),
                row.getClubProfileId(),
                row.getMemberName(),
                row.getRoleCode(),
                row.getNote(),
                row.getStatusCode(),
                mine,
                memberActive,
                live,
                available,
                time(row.getCreatedAt()),
                time(row.getUpdatedAt()),
                actions);
    }

    private Match toMatch(
            MentoringMatch row,
            ClubAccess access,
            Access rights,
            Set<Long> active,
            LocalDate today) {
        boolean mentor = id(access).equals(row.getMentorClubProfileId()),
                mentee = id(access).equals(row.getMenteeClubProfileId()),
                mine = mentor || mentee;
        List<String> actions = new ArrayList<>();

        if ("PROPOSED".equals(row.getStatusCode())) {
            if (mine) {
                if (!today.isAfter(row.getResponseDueDate())
                        && !(mentor ? row.isMentorAccepted() : row.isMenteeAccepted())
                        && active.contains(row.getMentorClubProfileId())
                        && active.contains(row.getMenteeClubProfileId())) {
                    actions.add("ACCEPT_MATCH");
                }

                actions.add("DECLINE_MATCH");
            }

            if (rights.manage()) {
                actions.add("CANCEL_MATCH");

                if (today.isAfter(row.getResponseDueDate())) {
                    actions.add("EXPIRE_MATCH");
                }
            }
        }

        if ("ACTIVE".equals(row.getStatusCode()) && (mine || rights.manage())) {
            actions.add("END_MATCH");
        }

        return new Match(
                row.getMentoringMatchId(),
                row.getMentorEnrollmentId(),
                row.getMenteeEnrollmentId(),
                row.getMentorClubProfileId(),
                row.getMenteeClubProfileId(),
                row.getMentorName(),
                row.getMenteeName(),
                row.getNote(),
                row.getStatusCode(),
                row.isMentorAccepted(),
                row.isMenteeAccepted(),
                row.getResponseDueDate(),
                mine,
                mentor ? "MENTOR" : mentee ? "MENTEE" : null,
                time(row.getCreatedAt()),
                time(row.getUpdatedAt()),
                actions);
    }

    private Event toEvent(MentoringEvent row, ClubAccess access, boolean all) {
        Long me = id(access);
        boolean reveal =
                all
                        || me.equals(row.getEnrollmentClubProfileId())
                        || me.equals(row.getMentorClubProfileId())
                        || me.equals(row.getMenteeClubProfileId());

        return new Event(
                row.getMentoringEventId(),
                row.getMentoringProgramId(),
                row.getMentoringEnrollmentId(),
                row.getMentoringMatchId(),
                row.getActionCode(),
                row.getFromStatusCode(),
                row.getToStatusCode(),
                reveal ? row.getNote() : "",
                reveal ? row.getActorName() : "",
                reveal ? row.getActorMode() : null,
                reveal ? row.getMentorName() : "",
                reveal ? row.getMenteeName() : "",
                row.getVersion(),
                time(row.getCreatedAt()));
    }

    private void notifyEvent(MentoringEvent event) {
        Stream.of(
                        event.getEnrollmentClubProfileId(),
                        event.getMentorClubProfileId(),
                        event.getMenteeClubProfileId())
                .filter(Objects::nonNull)
                .distinct()
                .forEach(
                        person ->
                                notifications.notifyClubProfile(
                                        person,
                                        new NotificationCommand(
                                                event.getClubId(),
                                                "MENTORING_STATUS",
                                                "멘토링 처리 알림",
                                                "멘토링 참여 또는 관계 상태가 변경되었습니다. 내 처리 이력을 확인해주세요.",
                                                "MENTORING_PROGRAM",
                                                event.getMentoringProgramId(),
                                                "/clubs/"
                                                        + event.getClubId()
                                                        + "/more/mentoring?status=ALL&programId="
                                                        + event.getMentoringProgramId()
                                                        + (event.getMentoringMatchId() == null
                                                                ? ""
                                                                : "&matchId="
                                                                        + event
                                                                                .getMentoringMatchId()),
                                                "mentoring-event:" + event.getMentoringEventId())));
    }

    private record Access(boolean view, boolean manage) {}

    private Access scopedRights(ClubAccess access, boolean admin) {
        Access rights = rights(access);

        if (admin) {
            requireView(rights);

            return rights;
        }

        return new Access(false, false);
    }

    private Access rights(ClubAccess access) {
        boolean manage = permissions.hasPermission(access, ClubCapability.MENTORING_MANAGE);

        return new Access(
                manage || permissions.hasPermission(access, ClubCapability.MENTORING_VIEW), manage);
    }

    private ClubAccess writeAccess(Long clubId, String userKey) {
        clubs.findForUpdate(clubId)
                .filter(Club::isActive)
                .orElseThrow(() -> notFound("Club", clubId));

        return access(clubId, userKey);
    }

    private ClubAccess access(Long clubId, String userKey) {
        ClubAccess access = accessResolver.requireActiveMember(clubId, userKey);

        features.requireFeatureEnabled(clubId, "MENTORING", "멘토링");

        return access;
    }

    private MentoringProgram program(Long clubId, Long programId) {
        return programs.findByMentoringProgramIdAndClubId(programId, clubId)
                .orElseThrow(() -> notFound("MentoringProgram", programId));
    }

    private MentoringEnrollment enrollment(Long clubId, Long programId, Long enrollmentId) {
        return enrollments
                .findByMentoringEnrollmentIdAndMentoringProgramIdAndClubId(
                        enrollmentId, programId, clubId)
                .orElseThrow(() -> notFound("MentoringEnrollment", enrollmentId));
    }

    private MentoringMatch match(Long clubId, Long programId, Long matchId) {
        return matches.findByMentoringMatchIdAndMentoringProgramIdAndClubId(
                        matchId, programId, clubId)
                .orElseThrow(() -> notFound("MentoringMatch", matchId));
    }

    private static boolean party(MentoringMatch match, ClubAccess access) {
        return id(access).equals(match.getMentorClubProfileId())
                || id(access).equals(match.getMenteeClubProfileId());
    }

    private static void visible(MentoringMatch match, ClubAccess access, Access rights) {
        if (!rights.view() && !party(match, access)) {
            throw notFound("MentoringMatch", match.getMentoringMatchId());
        }
    }

    private static void visible(MentoringEnrollment row, ClubAccess access, Access rights) {
        if (!rights.view() && !id(access).equals(row.getClubProfileId())) {
            throw notFound("MentoringEnrollment", row.getMentoringEnrollmentId());
        }
    }

    private static void requireView(Access rights) {
        if (!rights.view()) {
            throw forbidden("멘토링 운영 이력을 조회할 권한이 없습니다.");
        }
    }

    private static void requireManage(Access rights) {
        if (!rights.manage()) {
            throw forbidden("멘토링 운영 담당자만 처리할 수 있습니다.");
        }
    }

    private static void requireOpen(MentoringProgram program) {
        if (!"OPEN".equals(program.getStatusCode())) {
            throw conflict("이미 종료된 프로그램입니다.");
        }
    }

    private static void requireState(String state, Set<String> allowed) {
        if (!allowed.contains(state)) {
            throw conflict("현재 상태에서는 처리할 수 없습니다. 최신 이력을 확인해주세요.");
        }
    }

    private static Action action(String value) {
        try {
            return Action.valueOf(text(value, 30, true).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw validation("지원하지 않는 멘토링 처리입니다.");
        }
    }

    private static void target(Action action, EventRequest body) {
        boolean enrollment = body.enrollmentId() != null,
                mentor = body.mentorEnrollmentId() != null,
                mentee = body.menteeEnrollmentId() != null,
                match = body.matchId() != null;

        if (Stream.of(
                        body.enrollmentId(),
                        body.mentorEnrollmentId(),
                        body.menteeEnrollmentId(),
                        body.matchId())
                .filter(Objects::nonNull)
                .anyMatch(value -> value < 1)) {
            throw validation("유효한 처리 대상을 선택해주세요.");
        }

        boolean valid =
                switch (action) {
                    case ENROLL_MENTOR, ENROLL_MENTEE, CLOSE_PROGRAM ->
                            !enrollment && !mentor && !mentee && !match;
                    case WITHDRAW -> enrollment && !mentor && !mentee && !match;
                    case PROPOSE_MATCH -> !enrollment && mentor && mentee && !match;
                    default -> !enrollment && !mentor && !mentee && match;
                };

        if (!valid) {
            throw validation("이 작업에 필요한 대상만 정확히 선택해주세요.");
        }
    }

    private static void nonnegative(Integer value) {
        if (value == null || value < 0) {
            throw validation("이전 버전은 0 이상의 정수로 입력해주세요.");
        }
    }

    private static void version(Integer expected, int current) {
        nonnegative(expected);

        if (expected != current || current == Integer.MAX_VALUE) {
            throw conflict("다른 작업으로 프로그램이 변경되었습니다. 최신 정보를 불러온 뒤 확인해주세요.");
        }
    }

    private static Long id(ClubAccess access) {
        return access.clubProfile().getClubProfileId();
    }

    private static String name(ClubAccess access) {
        return access.clubProfile().getDisplayName();
    }

    private static LocalDate today() {
        return LocalDate.now(SEOUL);
    }

    private static LocalDateTime time(LocalDateTime value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.SECONDS);
    }

    private static PageRequest page(int page) {
        if (page < 0 || page > 10000) {
            throw validation("페이지 범위를 확인해주세요.");
        }

        return PageRequest.of(page, 30);
    }

    private static String text(String value, int max, boolean required) {
        String text = value == null ? "" : value.trim();

        if ((required && text.isEmpty()) || text.length() > max) {
            throw validation("필수 입력과 " + max + "자 이내 길이를 확인해주세요.");
        }

        return text;
    }

    private static String key(String value) {
        if (value == null
                || !value.trim()
                        .matches(
                                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
            throw validation("유효한 작업 번호가 필요합니다.");
        }

        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static String hash(Object... parts) {
        StringBuilder body = new StringBuilder();

        for (Object part : parts) {
            String value = Objects.toString(part, "<null>");

            body.append(value.length()).append(':').append(value);
        }

        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(body.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private static void activity() {
        ClubActivityContextHolder.setDetails("멘토링 참여·관계 기록을 처리했습니다.", "멘토링 처리를 완료하지 못했습니다.");
    }

    private static SemoException.ValidationException validation(String message) {
        return new SemoException.ValidationException(message);
    }

    private static SemoException.ConflictException conflict(String message) {
        return new SemoException.ConflictException(message);
    }

    private static SemoException.ForbiddenException forbidden(String message) {
        return new SemoException.ForbiddenException(message);
    }

    private static SemoException.ResourceNotFoundException notFound(String type, Long id) {
        return new SemoException.ResourceNotFoundException(type, "id", id);
    }
}
