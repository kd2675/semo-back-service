package semo.back.service.feature.handover.biz;

import java.util.List;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.attachment.biz.ResourceAttachmentPolicy;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;

@Service
@RequiredArgsConstructor
public class HandoverReferenceService {
    private final DocumentVersionRepository versions;
    private final DocumentRecordRepository documentRecords;
    private final DecisionRecordRepository decisions;
    private final TodoItemRepository todos;
    private final ResourceAttachmentPolicy policy;
    private final ClubFeatureService features;

    private static final ObjectMapper JSON = new ObjectMapper();

    public record Reference(@NotBlank String type, @NotNull @Positive Long id, Integer version) {}

    public record SavedReference(
            String type, Long id, Integer version, String title, String status) {}

    public record View(
            String type,
            Long id,
            Integer version,
            String title,
            String statusAtTransfer,
            String currentStatus,
            String targetPath,
            boolean available) {}

    public String capture(ClubAccess access, List<Reference> requested) {
        if (requested == null) {
            return "[]";
        }

        if (requested.size() > 20) {
            throw new SemoException.ValidationException("관련 자료는 20개까지 연결할 수 있습니다.");
        }

        var captured = requested.stream().distinct().map(ref -> resolve(access, ref)).toList();

        try {
            return JSON.writeValueAsString(captured);
        } catch (Exception error) {
            throw new IllegalStateException("Cannot serialize handover references", error);
        }
    }

    private SavedReference resolve(ClubAccess access, Reference ref) {
        Long clubId = access.club().getClubId();

        return switch (ref.type()) {
            case "DOCUMENT" -> {
                requireEnabled(clubId, "DOCUMENT_LIBRARY");

                var detail =
                        documentRecords
                                .findByDocumentIdAndClubId(ref.id(), clubId)
                                .filter(d -> "PUBLISHED".equals(d.getStatusCode()))
                                .orElseThrow(
                                        () ->
                                                new SemoException.ResourceNotFoundException(
                                                        "발행 문서", "documentId", ref.id()));
                int version = ref.version() == null ? detail.getPublishedVersion() : ref.version();
                var document =
                        versions.findByDocumentIdAndClubIdAndVersionNumber(
                                        ref.id(), clubId, version)
                                .orElseThrow(
                                        () ->
                                                new SemoException.ResourceNotFoundException(
                                                        "문서 발행본", "version", version));

                yield new SavedReference(
                        ref.type(), ref.id(), version, document.getTitle(), "발행 " + version + "판");
            }
            case "TODO_ITEM" -> {
                requireEnabled(clubId, "TODO");

                policy.requireCanView(access, ref.type(), ref.id());

                var todo = todos.findById(ref.id()).orElseThrow();

                yield new SavedReference(
                        ref.type(), ref.id(), null, todo.getTitle(), todo.getStatusCode());
            }
            case "DECISION_RECORD" -> {
                requireEnabled(clubId, "DECISION_LOG");

                policy.requireCanView(access, ref.type(), ref.id());

                var decision =
                        decisions
                                .findByDecisionRecordIdAndClubIdAndDeletedFalse(ref.id(), clubId)
                                .orElseThrow();

                if (!List.of("CONFIRMED", "SUPERSEDED").contains(decision.getStatusCode())) {
                    throw new SemoException.ValidationException("확정된 결정만 연결할 수 있습니다.");
                }

                yield new SavedReference(
                        ref.type(), ref.id(), null, decision.getTitle(), decision.getStatusCode());
            }
            default -> throw new SemoException.ValidationException("지원하지 않는 연결 자료입니다.");
        };
    }

    public List<View> view(ClubAccess access, String json) {
        return read(json).stream()
                .map(
                        saved -> {
                            try {
                                var current =
                                        resolve(
                                                access,
                                                new Reference(
                                                        saved.type(), saved.id(), saved.version()));
                                String status = current.status();
                                String path = "/clubs/" + access.club().getClubId();

                                if (saved.type().equals("DOCUMENT")) {
                                    var latest =
                                            documentRecords
                                                    .findByDocumentIdAndClubId(
                                                            saved.id(), access.club().getClubId())
                                                    .orElseThrow();

                                    status = "발행 " + latest.getPublishedVersion() + "판";
                                    path +=
                                            "/more/documents/"
                                                    + saved.id()
                                                    + "?version="
                                                    + saved.version();
                                } else if (saved.type().equals("TODO_ITEM")) {
                                    path += "/more/todos#todo-" + saved.id();
                                } else {
                                    path += "/more/decisions#decision-" + saved.id();
                                }

                                return new View(
                                        saved.type(),
                                        saved.id(),
                                        saved.version(),
                                        saved.title(),
                                        saved.status(),
                                        status,
                                        path,
                                        true);
                            } catch (SemoException error) {
                                return new View(
                                        saved.type(),
                                        saved.id(),
                                        saved.version(),
                                        "현재 열람할 수 없는 자료",
                                        null,
                                        "삭제·보관 또는 권한 변경",
                                        null,
                                        false);
                            }
                        })
                .toList();
    }

    private void requireEnabled(Long clubId, String feature) {
        if (!features.isFeatureEnabled(clubId, feature)) {
            throw new SemoException.ForbiddenException("원본 기능이 비활성화되어 있습니다.");
        }
    }

    private List<SavedReference> read(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }

        try {
            return JSON.readValue(json, new TypeReference<List<SavedReference>>() {});
        } catch (Exception error) {
            throw new IllegalStateException("Cannot read handover reference history", error);
        }
    }

    public List<View> options(ClubAccess access) {
        var refs = new java.util.ArrayList<Reference>();

        if (features.isFeatureEnabled(access.club().getClubId(), "DOCUMENT_LIBRARY")) {
            documentRecords
                    .findVisible(access.club().getClubId(), false, PageRequest.of(0, 30))
                    .forEach(
                            d ->
                                    refs.add(
                                            new Reference(
                                                    "DOCUMENT",
                                                    d.getDocumentId(),
                                                    d.getPublishedVersion())));
        }

        if (features.isFeatureEnabled(access.club().getClubId(), "TODO")) {
            todos.findByClubIdOrderByTodoItemIdDesc(
                            access.club().getClubId(), PageRequest.of(0, 30))
                    .forEach(t -> refs.add(new Reference("TODO_ITEM", t.getTodoItemId(), null)));
        }

        if (features.isFeatureEnabled(access.club().getClubId(), "DECISION_LOG")) {
            decisions
                    .findRecentConfirmed(access.club().getClubId(), PageRequest.of(0, 30))
                    .forEach(
                            d ->
                                    refs.add(
                                            new Reference(
                                                    "DECISION_RECORD",
                                                    d.getDecisionRecordId(),
                                                    null)));
        }

        var result = new java.util.ArrayList<View>();

        for (var ref : refs) {
            try {
                result.addAll(view(access, capture(access, List.of(ref))));
            } catch (SemoException ignored) {
                /* Source permissions apply before exposing titles. */
            }
        }

        return result;
    }
}
