package semo.back.service.feature.course.biz;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.course.vo.CourseDtos.*;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubCourseService {
    public static final String FEATURE = "TRAINING_COURSE";

    private final CourseCohortRepository cohorts;
    private final CourseInstructorRepository instructors;
    private final CourseEventRepository events;
    private final CourseOperationRepository operations;
    private final CourseMemberQuery members;
    private final ClubRepository clubs;
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final ClubNotificationPublisher notifications;

    public enum Mode {
        USER,
        ADMIN,
        TEACHING
    }

    /**
     * 화면 목적에 따라 공개 소개와 배정받은 소개의 조회 범위를 제한한다.
     *
     * 처리 규칙: 운영 조회 권한과 강사 배정은 별도로 검사하며 회원 목록에 초안을 노출하지 않는다.
     */
    public Home list(
            Long clubId,
            String userKey,
            Mode mode,
            String scope,
            String status,
            String search,
            int page) {
        var access = access(clubId, userKey, mode);

        oneOf(status, Set.of("ALL", "DRAFT", "PUBLISHED", "HIDDEN"));
        oneOf(scope, Set.of("ALL"));

        var result =
                cohorts.search(
                        clubId,
                        mode == Mode.ADMIN,
                        mode == Mode.TEACHING ? "TEACHING" : scope,
                        actor(access),
                        status,
                        search(search),
                        page(page));

        return new Home(
                new Page<>(summaries(result.getContent()), page, result.hasNext()),
                rights(access, null, mode));
    }

    private List<Summary> summaries(List<CourseCohort> rows) {
        var ids = rows.stream().map(CourseCohort::getCohortId).toList();
        var teachers =
                ids.isEmpty()
                        ? Map.<Long, CourseInstructor>of()
                        : instructors.findByCohortIdInAndEndedAtIsNull(ids).stream()
                                .collect(
                                        java.util.stream.Collectors.toMap(
                                                CourseInstructor::getCohortId,
                                                java.util.function.Function.identity()));

        return rows.stream()
                .map(
                        c ->
                                new Summary(
                                        c.getCohortId(),
                                        c.getTitle(),
                                        c.getDescription(),
                                        displayStatus(c),
                                        teachers.containsKey(c.getCohortId())
                                                ? teachers.get(c.getCohortId()).getDisplayName()
                                                : null))
                .toList();
    }

    /**
     * 공개된 강의·레슨 소개와 강사의 공개 연락처를 조회한다.
     *
     * 처리 규칙: 회원에게 숨긴 안내는 직접 주소로도 조회하지 못하며 기존 비공개 연락처·계좌는 반환하지 않는다.
     */
    public Detail detail(Long clubId, String key, Long id, Mode mode) {
        var access = access(clubId, key, mode);
        var c = course(clubId, id);

        visible(c, access, mode);

        var staff = instructors.findByCohortIdAndEndedAtIsNull(id).orElse(null);

        return new Detail(
                id,
                c.getRevision(),
                c.getTitle(),
                c.getDescription(),
                displayStatus(c),
                c.getTuitionInstructions(),
                staff == null
                        ? null
                        : new Instructor(
                                staff.getInstructorId(),
                                staff.getClubProfileId(),
                                staff.getDisplayName(),
                                staff.getIntroduction(),
                                staff.getPublicContactText()),
                rights(access, id, mode));
    }

    public Page<Member> candidates(Long clubId, String key, String query, int page) {
        var access = access(clubId, key, Mode.ADMIN);
        requireManage(access);

        var rows = members.candidates(clubId, search(query), page(page));

        return new Page<>(
                rows.map(
                                p ->
                                        new Member(
                                                p.getClubProfileId(),
                                                p.getDisplayName(),
                                                p.getTagline(),
                                                p.getClubProfileId().equals(actor(access))))
                        .getContent(),
                page,
                rows.hasNext());
    }

    private ClubAccess access(Long clubId, String key, Mode mode) {
        var a = accessResolver.requireActiveMember(clubId, key);

        features.requireFeatureEnabled(clubId, FEATURE, "강의·레슨 안내");

        if (mode == Mode.ADMIN
                && !permissions.hasAnyPermission(
                        a, ClubCapability.COURSE_VIEW, ClubCapability.COURSE_MANAGE)) {
            throw forbidden();
        }

        return a;
    }

    private Access rights(ClubAccess a, Long id, Mode mode) {
        boolean teacher =
                id != null
                        && instructors.existsByCohortIdAndClubProfileIdAndEndedAtIsNull(
                                id, actor(a));

        return new Access(
                mode == Mode.TEACHING && teacher || mode == Mode.ADMIN && canRead(a),
                mode == Mode.ADMIN && canManage(a),
                mode == Mode.TEACHING && teacher,
                instructors.existsByClubIdAndClubProfileIdAndEndedAtIsNull(
                        a.club().getClubId(), actor(a)));
    }

    private boolean canRead(ClubAccess a) {
        return permissions.hasAnyPermission(
                a, ClubCapability.COURSE_VIEW, ClubCapability.COURSE_MANAGE);
    }

    private boolean canManage(ClubAccess a) {
        return permissions.hasPermission(a, ClubCapability.COURSE_MANAGE);
    }

    private void requireManage(ClubAccess a) {
        if (!canManage(a)) {
            throw forbidden();
        }
    }

    private void requireTeacher(ClubAccess a, Long id) {
        if (!instructors.existsByCohortIdAndClubProfileIdAndEndedAtIsNull(id, actor(a))) {
            throw forbidden();
        }
    }

    private void requireStaff(ClubAccess a, Long id, Mode mode, boolean write) {
        if (mode == Mode.TEACHING) {
            requireTeacher(a, id);
        } else if (mode != Mode.ADMIN) {
            throw forbidden();
        } else if (write) {
            requireManage(a);
        } else if (!canRead(a)) {
            throw forbidden();
        }
    }

    private void visible(CourseCohort c, ClubAccess a, Mode mode) {
        if (mode == Mode.TEACHING) {
            requireTeacher(a, c.getCohortId());
        }

        if (mode == Mode.USER && !isPublished(c)) {
            throw missing(c.getCohortId());
        }
    }

    private CourseCohort course(Long clubId, Long id) {
        return cohorts.findByCohortIdAndClubId(id, clubId).orElseThrow(() -> missing(id));
    }

    private boolean isPublished(CourseCohort c) {
        return Set.of("PUBLISHED", "OPEN", "ACTIVE").contains(c.getStatusCode());
    }

    private String displayStatus(CourseCohort c) {
        return isPublished(c)
                ? "PUBLISHED"
                : "DRAFT".equals(c.getStatusCode()) ? "DRAFT" : "HIDDEN";
    }

    private Long actor(ClubAccess a) {
        return a.clubProfile().getClubProfileId();
    }

    private void activeProfile(Long clubId, Long id) {
        if (members.active(clubId, id) != 1) {
            throw invalid("현재 모임의 활동 중인 회원을 선택해주세요.");
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }

    private PageRequest page(int value) {
        if (value < 0 || value > 10000) {
            throw invalid("페이지를 확인해주세요.");
        }

        return PageRequest.of(value, 20);
    }

    private String search(String value) {
        String s = text(value, 100, false);

        return s.isEmpty()
                ? ""
                : "%"
                        + s.toLowerCase(Locale.ROOT)
                                .replace("!", "!!")
                                .replace("%", "!%")
                                .replace("_", "!_")
                        + "%";
    }

    private String text(String value, int max, boolean required) {
        String s = value == null ? "" : value.trim();

        if (s.length() > max || required && s.isEmpty()) {
            throw invalid("필수 내용과 입력 길이를 확인해주세요.");
        }

        return s;
    }

    private void oneOf(String value, Set<String> options) {
        if (value == null || !options.contains(value)) {
            throw invalid("지원하는 상태나 작업을 선택해주세요.");
        }
    }

    private SemoException.ValidationException invalid(String value) {
        return new SemoException.ValidationException(value);
    }

    private SemoException.ConflictException conflict(String value) {
        return new SemoException.ConflictException(value);
    }

    private SemoException.ForbiddenException forbidden() {
        return new SemoException.ForbiddenException("이 레슨에서 요청한 작업을 수행할 권한이 없습니다.");
    }

    private SemoException.ResourceNotFoundException missing(Long id) {
        return new SemoException.ResourceNotFoundException("강의·레슨 안내 기록", "id", id);
    }

    /**
     * 소개 생성과 변경을 같은 모임 잠금 안에서 처리한다.
     *
     * 처리 규칙: 요청 식별자로 중복 저장을 방지하고 기존 화면의 버전이 달라졌으면 재확인을 요청한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "강의·레슨 안내")
    public Saved saveCohort(Long clubId, String key, Long id, Mode mode, CohortInput input) {
        var a = locked(clubId, key, mode);

        if (id == null) {
            if (mode != Mode.ADMIN) {
                throw forbidden();
            }
            requireManage(a);
        } else {
            requireStaff(a, id, mode, true);
        }

        String hash = hash("cohort:" + id, input);
        var replay = replay(a, input.requestKey(), hash);

        if (replay != null) {
            return replay;
        }

        var c =
                id == null
                        ? CourseCohort.builder()
                                .clubId(clubId)
                                .revision(0L)
                                .statusCode("DRAFT")
                                .build()
                        : course(clubId, id);

        if (id != null) {
            revision(c, input.revision());
        }

        c.setTitle(text(input.title(), 160, true));
        c.setDescription(text(input.description(), 10000, true));
        c.setTuitionInstructions(text(input.paymentGuide(), 2000, false));

        // 이전 필수 컬럼은 신규 소개 저장 호환값만 사용하며 정원·모집·수강료 계약에는 포함하지 않는다.
        if (id == null) {
            c.setCohortLabel("");
            c.setCapacity(1);
            c.setTuitionAmount(BigDecimal.ZERO);
        }

        cohorts.save(c);

        return finish(a, c, input.requestKey(), hash, "COURSE_SAVED", "레슨 안내를 저장했습니다.", false);
    }

    /**
     * 소개를 회원에게 공개하거나 숨긴다.
     *
     * 처리 규칙: 소개·강사 소개·공개 연락처를 확인한 뒤 공개하며 숨김은 목록·게시판·직접 주소에 동일하게 적용한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "강의·레슨 안내")
    public Saved courseAction(
            Long clubId, String key, Long id, Mode mode, String action, Command input) {
        var a = locked(clubId, key, mode);

        requireStaff(a, id, mode, true);

        var c = course(clubId, id);

        oneOf(action, Set.of("publish", "hide"));

        String hash = hash("course:" + id + ":" + action, input);
        var replay = replay(a, input.requestKey(), hash);

        if (replay != null) {
            return replay;
        }

        revision(c, input.revision());

        if ("publish".equals(action)) {
            if (isPublished(c)) {
                throw conflict("이미 공개된 소개입니다.");
            }
            if (c.getDescription().isBlank()) {
                throw conflict("강의·레슨 소개를 입력해주세요.");
            }

            var teacher =
                    instructors
                            .findByCohortIdAndEndedAtIsNull(id)
                            .orElseThrow(() -> conflict("강사를 먼저 배정해주세요."));

            activeProfile(clubId, teacher.getClubProfileId());

            if (teacher.getIntroduction().isBlank()) {
                throw invalid("강사 소개를 먼저 입력해주세요.");
            }
            if (teacher.getPublicContactText().isBlank()) {
                throw invalid("회원에게 공개할 강사 연락처를 먼저 입력해주세요.");
            }

            c.setStatusCode("PUBLISHED");
        } else {
            if (!isPublished(c)) {
                throw conflict("현재 공개되어 있지 않습니다.");
            }

            c.setStatusCode("HIDDEN");
        }

        return finish(
                a,
                c,
                input.requestKey(),
                hash,
                "COURSE_" + action.toUpperCase(Locale.ROOT),
                "publish".equals(action) ? "소개를 공개했습니다." : "소개를 숨겼습니다.",
                false);
    }

    /**
     * 활동 중인 모임 회원을 강사로 배정하고 교체 전 배정 정보를 보존한다.
     *
     * 처리 규칙: 교체된 강사의 운영 접근은 즉시 종료하고 이전 배정 이력은 보존한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "강의·레슨 안내")
    public Saved assign(Long clubId, String key, Long id, InstructorInput input) {
        var a = locked(clubId, key, Mode.ADMIN);

        requireManage(a);

        var c = course(clubId, id);
        String hash = hash("instructor:" + id, input);
        var replay = replay(a, input.requestKey(), hash);

        if (replay != null) {
            return replay;
        }

        revision(c, input.revision());

        activeProfile(clubId, input.clubProfileId());
        instructors
                .findByCohortIdAndEndedAtIsNull(id)
                .ifPresent(
                        i -> {
                            i.setEndedAt(now());

                            notify(
                                    c,
                                    i.getClubProfileId(),
                                    input.requestKey() + ":ended",
                                    "강사 배정이 종료되었습니다.",
                                    false);
                        });
        instructors.save(
                CourseInstructor.builder()
                        .clubId(clubId)
                        .cohortId(id)
                        .clubProfileId(input.clubProfileId())
                        .displayName(text(input.displayName(), 100, true))
                        .introduction(text(input.introduction(), 1000, false))
                        .publicContactText(text(input.contactText(), 200, false))
                        .contactText("")
                        .bankName("")
                        .accountNumber("")
                        .accountHolder("")
                        .assignedAt(now())
                        .build());

        if (isPublished(c)) {
            c.setStatusCode("HIDDEN");
        }

        notify(
                c,
                input.clubProfileId(),
                input.requestKey(),
                "강사로 배정되었습니다. 내 소개 관리에서 소개와 공개 연락처를 확인해주세요.",
                true);

        return finish(
                a,
                c,
                input.requestKey(),
                hash,
                "INSTRUCTOR_ASSIGNED",
                text(input.reason(), 1000, true),
                false);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "강의·레슨 안내")
    public Saved instructorProfile(
            Long clubId, String key, Long id, Mode mode, InstructorProfileInput input) {
        var a = locked(clubId, key, mode);

        requireStaff(a, id, mode, true);

        var c = course(clubId, id);
        String hash = hash("instructorProfile:" + id, input);
        var replay = replay(a, input.requestKey(), hash);

        if (replay != null) {
            return replay;
        }

        revision(c, input.revision());

        var i = instructors.findByCohortIdAndEndedAtIsNull(id).orElseThrow(this::forbidden);

        i.setDisplayName(text(input.displayName(), 100, true));
        i.setIntroduction(text(input.introduction(), 1000, isPublished(c)));
        i.setPublicContactText(text(input.contactText(), 200, isPublished(c)));

        return finish(
                a, c, input.requestKey(), hash, "INSTRUCTOR_PROFILE_UPDATED", "공개 강사 소개 변경", false);
    }

    private ClubAccess locked(Long clubId, String key, Mode mode) {
        // 같은 모임의 소개와 강사 정보 변경을 직렬화해 동시 공개·편집의 충돌을 막는다.
        clubs.findForUpdate(clubId).orElseThrow(() -> missing(clubId));

        return access(clubId, key, mode);
    }

    private void revision(CourseCohort c, Long revision) {
        if (!Objects.equals(c.getRevision(), revision)) {
            throw conflict("다른 변경이 반영되었습니다. 최신 내용을 확인한 뒤 다시 시도해주세요.");
        }
    }

    private String hash(String route, Object body) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest((route + ":" + body).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("요청 식별자를 생성할 수 없습니다.", e);
        }
    }

    private Saved replay(ClubAccess a, String requestKey, String hash) {
        try {
            if (!UUID.fromString(requestKey).toString().equals(requestKey)) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException | NullPointerException e) {
            throw invalid("요청 식별자가 올바르지 않습니다.");
        }

        var previous =
                operations.findByClubIdAndRequestKey(a.club().getClubId(), requestKey).orElse(null);

        if (previous == null) {
            return null;
        }

        if (!previous.getActorProfileId().equals(actor(a))
                || !previous.getPayloadHash().equals(hash)) {
            throw conflict("이미 다른 작업에 사용된 요청 식별자입니다.");
        }

        return new Saved(previous.getCohortId());
    }

    private Saved finish(
            ClubAccess a,
            CourseCohort c,
            String requestKey,
            String hash,
            String action,
            String detail,
            boolean privateEvent) {
        return finish(a, c, requestKey, hash, action, detail, privateEvent, null);
    }

    private Saved finish(
            ClubAccess a,
            CourseCohort c,
            String requestKey,
            String hash,
            String action,
            String detail,
            boolean privateEvent,
            Long subjectId) {
        c.setRevision(c.getRevision() + 1);
        cohorts.save(c);

        event(a, c, action, detail, privateEvent, subjectId);

        operations.save(
                CourseOperation.builder()
                        .clubId(c.getClubId())
                        .cohortId(c.getCohortId())
                        .requestKey(requestKey)
                        .payloadHash(hash)
                        .actorProfileId(actor(a))
                        .build());

        ClubActivityContextHolder.setSource("COURSE", c.getCohortId(), null);
        ClubActivityContextHolder.setSuccessDetail(
                c.getTitle() + " · " + (privateEvent ? "개별 기록 처리" : detail));

        return new Saved(c.getCohortId());
    }

    private void event(
            ClubAccess a, CourseCohort c, String action, String detail, boolean privateEvent) {
        event(a, c, action, detail, privateEvent, null);
    }

    private void event(
            ClubAccess a,
            CourseCohort c,
            String action,
            String detail,
            boolean privateEvent,
            Long subjectId) {
        events.save(
                CourseEvent.builder()
                        .clubId(c.getClubId())
                        .cohortId(c.getCohortId())
                        .actorProfileId(actor(a))
                        .actorName(a.clubProfile().getDisplayName())
                        .actionCode(action)
                        .subjectId(subjectId)
                        .detailText(detail)
                        .privateEvent(privateEvent)
                        .build());
    }

    private void notify(
            CourseCohort c, Long profileId, String requestKey, String message, boolean teacher) {
        notifications.notifyClubProfile(
                profileId,
                new NotificationCommand(
                        c.getClubId(),
                        "COURSE_UPDATE",
                        c.getTitle(),
                        message,
                        "COURSE",
                        c.getCohortId(),
                        "/clubs/"
                                + c.getClubId()
                                + "/more/courses/"
                                + (teacher ? "teaching/" : "")
                                + c.getCohortId(),
                        "course:" + requestKey));
    }
}
