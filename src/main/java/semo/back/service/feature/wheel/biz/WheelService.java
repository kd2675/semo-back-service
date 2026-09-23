package semo.back.service.feature.wheel.biz;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.*;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.position.biz.*;
import semo.back.service.feature.wheel.vo.WheelDtos;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class WheelService {
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final ClubRepository clubs;
    private final WheelRecordRepository wheels;
    private final WheelEventRepository events;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public WheelDtos.Page list(
            Long clubId, String userKey, boolean admin, String status, String query, int page) {
        var access = access(clubId, userKey, admin);

        if (status == null || !Set.of("ALL", "ACTIVE", "ARCHIVED").contains(status)) {
            throw invalid("돌림판 상태를 확인해주세요.");
        }
        if (query == null || query.length() > 100) {
            throw invalid("검색어는 100자 이내로 입력해주세요.");
        }

        String term = query.trim().toLowerCase(Locale.ROOT);

        term =
                term.isEmpty()
                        ? ""
                        : "%" + term.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";

        var rows = wheels.search(clubId, status, term, page(page));

        return new WheelDtos.Page(
                rows.map(
                                w ->
                                        new WheelDtos.Summary(
                                                w.getWheelId(),
                                                w.getTitle(),
                                                w.getStatusCode(),
                                                w.getSpinCount()))
                        .toList(),
                page,
                rows.hasNext(),
                !admin || manager(access));
    }

    public WheelDtos.Detail detail(Long clubId, String userKey, Long id, boolean admin, int page) {
        var access = access(clubId, userKey, admin);

        return detail(
                wheels.findByWheelIdAndClubId(id, clubId).orElseThrow(() -> missing(id)),
                access,
                admin,
                page);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public WheelDtos.Detail create(
            Long clubId, String userKey, boolean admin, WheelDtos.SaveRequest input) {
        var access = access(clubId, userKey, admin);

        if (admin && !manager(access)) {
            throw forbidden();
        }

        var request = validate(input);
        String digest = hash(request);

        clubs.findForUpdate(clubId).orElseThrow(() -> missing(clubId));

        var prior = wheels.findByClubIdAndRequestKey(clubId, request.requestKey());

        if (prior.isPresent()) {
            var w = prior.get();

            if (!w.getCreatedByProfileId().equals(profile(access))
                    || !w.getRequestHash().equals(digest)) {
                throw conflict("같은 요청 번호로 다른 돌림판을 저장할 수 없습니다.");
            }

            return detail(w, access, admin, 0);
        }

        var w =
                wheels.saveAndFlush(
                        WheelRecord.builder()
                                .clubId(clubId)
                                .title(request.title())
                                .description(request.description())
                                .candidatesJson(JSON.writeValueAsString(request.candidates()))
                                .statusCode("ACTIVE")
                                .revision(0L)
                                .spinCount(0L)
                                .createdByProfileId(profile(access))
                                .requestKey(request.requestKey())
                                .requestHash(digest)
                                .build());

        record(
                w,
                access,
                "CREATE",
                request.requestKey(),
                hash(List.of("CREATE", request)),
                null,
                null);

        return detail(w, access, admin, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public WheelDtos.Detail edit(
            Long clubId, String userKey, Long id, boolean admin, WheelDtos.SaveRequest input) {
        var access = access(clubId, userKey, admin);
        var w = lock(clubId, id);
        requireManage(w, access, admin);

        var request = validate(input);
        String digest = hash(List.of("EDIT", request));

        if (replay(w, access, request.requestKey(), digest).isPresent()) {
            return detail(w, access, admin, 0);
        }

        revision(w, request.revision());

        active(w);
        w.edit(
                request.title(),
                request.description(),
                JSON.writeValueAsString(request.candidates()));
        wheels.flush();
        record(w, access, "EDIT", request.requestKey(), digest, null, null);

        return detail(w, access, admin, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public WheelDtos.Detail changeStatus(
            Long clubId,
            String userKey,
            Long id,
            boolean admin,
            boolean archive,
            WheelDtos.ActionRequest request) {
        var access = access(clubId, userKey, admin);
        var w = lock(clubId, id);
        requireManage(w, access, admin);
        validate(request);

        String type = archive ? "ARCHIVE" : "RESTORE", digest = hash(List.of(type, request));

        if (replay(w, access, request.requestKey(), digest).isPresent()) {
            return detail(w, access, admin, 0);
        }

        revision(w, request.revision());
        if (!w.getStatusCode().equals(archive ? "ACTIVE" : "ARCHIVED")) {
            throw conflict("돌림판 상태가 변경되었습니다.");
        }

        w.transition(archive ? "ARCHIVED" : "ACTIVE");
        wheels.flush();
        record(w, access, type, request.requestKey(), digest, null, null);

        return detail(w, access, admin, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public WheelDtos.Spin spin(
            Long clubId, String userKey, Long id, WheelDtos.ActionRequest request) {
        var access = access(clubId, userKey, false);
        var w = lock(clubId, id);
        validate(request);

        String digest = hash(List.of("SPIN", request));
        var replay = replay(w, access, request.requestKey(), digest);

        if (replay.isPresent()) {
            return spinDto(replay.get());
        }

        revision(w, request.revision());

        active(w);

        // Select once on the server; client animation never determines the outcome.
        int selected = RANDOM.nextInt(candidates(w.getCandidatesJson()).size());
        long number = w.nextSpin();

        wheels.flush();

        return spinDto(record(w, access, "SPIN", request.requestKey(), digest, number, selected));
    }

    private WheelDtos.Detail detail(WheelRecord w, ClubAccess a, boolean admin, int page) {
        var history =
                events.findByWheelIdAndEventTypeOrderByEventIdDesc(
                        w.getWheelId(), "SPIN", page(page));

        return new WheelDtos.Detail(
                w.getWheelId(),
                w.getRevision(),
                w.getTitle(),
                w.getDescription(),
                candidates(w.getCandidatesJson()),
                w.getStatusCode(),
                w.getSpinCount(),
                canManage(w, a, admin),
                !admin && w.getStatusCode().equals("ACTIVE"),
                history.map(this::spinDto).toList(),
                page,
                history.hasNext());
    }

    private WheelDtos.Spin spinDto(WheelEvent e) {
        var choices = candidates(e.getCandidatesJson());

        return new WheelDtos.Spin(
                e.getEventId(),
                e.getSpinNumber(),
                e.getTitle(),
                choices,
                e.getSelectedIndex(),
                choices.get(e.getSelectedIndex()),
                e.getActorName(),
                e.getCreatedAt());
    }

    private WheelEvent record(
            WheelRecord w,
            ClubAccess a,
            String type,
            String key,
            String digest,
            Long number,
            Integer selected) {
        return events.saveAndFlush(
                WheelEvent.builder()
                        .wheelId(w.getWheelId())
                        .actorProfileId(profile(a))
                        .actorName(a.clubProfile().getDisplayName())
                        .eventType(type)
                        .requestKey(key)
                        .requestHash(digest)
                        .title(w.getTitle())
                        .candidatesJson(w.getCandidatesJson())
                        .wheelRevision(w.getRevision())
                        .spinNumber(number)
                        .selectedIndex(selected)
                        .build());
    }

    private Optional<WheelEvent> replay(WheelRecord w, ClubAccess a, String key, String digest) {
        var prior = events.findByWheelIdAndRequestKey(w.getWheelId(), key);

        if (prior.isPresent()
                && (!prior.get().getActorProfileId().equals(profile(a))
                        || !prior.get().getRequestHash().equals(digest))) {
            throw conflict("같은 요청 번호로 다른 작업을 처리할 수 없습니다.");
        }

        return prior;
    }

    private WheelDtos.SaveRequest validate(WheelDtos.SaveRequest r) {
        if (r == null) {
            throw invalid("돌림판 내용을 입력해주세요.");
        }
        uuid(r.requestKey());

        String title = text(r.title(), 100, "제목");

        if (r.description() == null || r.description().length() > 2000) {
            throw invalid("설명은 2,000자 이내로 입력해주세요.");
        }
        if (r.candidates() == null || r.candidates().size() < 2 || r.candidates().size() > 30) {
            throw invalid("후보는 2~30개로 입력해주세요.");
        }

        var choices =
                r.candidates().stream()
                        .map(v -> Normalizer.normalize(text(v, 80, "후보"), Normalizer.Form.NFC))
                        .toList();

        if (choices.stream().map(v -> v.toLowerCase(Locale.ROOT)).distinct().count()
                != choices.size()) {
            throw invalid("중복된 후보는 하나만 입력해주세요.");
        }

        return new WheelDtos.SaveRequest(
                title, r.description().trim(), choices, r.revision(), r.requestKey());
    }

    private void validate(WheelDtos.ActionRequest r) {
        if (r == null || r.revision() == null || r.revision() < 0) {
            throw invalid("버전을 확인해주세요.");
        }
        uuid(r.requestKey());
    }

    private List<String> candidates(String json) {
        return JSON.readValue(json, new TypeReference<List<String>>() {});
    }

    private ClubAccess access(Long clubId, String key, boolean admin) {
        var a = accessResolver.requireActiveMember(clubId, key);

        features.requireFeatureEnabled(clubId, "RANDOM_WHEEL", "돌림판");

        if (admin
                && !permissions.hasAnyPermission(
                        a, ClubCapability.WHEEL_VIEW, ClubCapability.WHEEL_MANAGE)) {
            throw forbidden();
        }

        return a;
    }

    private boolean manager(ClubAccess a) {
        return permissions.hasPermission(a, ClubCapability.WHEEL_MANAGE);
    }

    private boolean canManage(WheelRecord w, ClubAccess a, boolean admin) {
        return admin ? manager(a) : w.getCreatedByProfileId().equals(profile(a));
    }

    private void requireManage(WheelRecord w, ClubAccess a, boolean admin) {
        if (!canManage(w, a, admin)) {
            throw forbidden();
        }
    }

    private Long profile(ClubAccess a) {
        return a.clubProfile().getClubProfileId();
    }

    private WheelRecord lock(Long clubId, Long id) {
        return wheels.lock(clubId, id).orElseThrow(() -> missing(id));
    }

    private void active(WheelRecord w) {
        if (!w.getStatusCode().equals("ACTIVE")) {
            throw conflict("보관한 돌림판은 다시 사용한 뒤 돌릴 수 있습니다.");
        }
    }

    private void revision(WheelRecord w, Long revision) {
        if (!Objects.equals(w.getRevision(), revision)) {
            throw conflict("후보나 상태가 변경되었습니다. 최신 내용을 확인하고 다시 시도해주세요.");
        }
    }

    private PageRequest page(int page) {
        if (page < 0 || page > 10000) {
            throw invalid("페이지 번호를 확인해주세요.");
        }

        return PageRequest.of(page, 20);
    }

    private String text(String value, int max, String name) {
        if (value == null || value.isBlank() || value.length() > max) {
            throw invalid(name + "은 1~" + max + "자로 입력해주세요.");
        }

        return value.trim();
    }

    private void uuid(String key) {
        try {
            if (key == null || !UUID.fromString(key).toString().equals(key)) {
                throw new IllegalArgumentException();
            }
        } catch (RuntimeException e) {
            throw invalid("요청 번호를 확인해주세요.");
        }
    }

    private String hash(Object value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            JSON.writeValueAsString(value)
                                                    .getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private SemoException.ValidationException invalid(String message) {
        return new SemoException.ValidationException(message);
    }

    private SemoException.ConflictException conflict(String message) {
        return new SemoException.ConflictException(message);
    }

    private SemoException.ForbiddenException forbidden() {
        return new SemoException.ForbiddenException("돌림판 관리 권한이 없습니다.");
    }

    private SemoException.ResourceNotFoundException missing(Long id) {
        return new SemoException.ResourceNotFoundException("돌림판", "id", id);
    }
}
