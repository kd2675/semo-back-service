package semo.back.service.feature.document.biz;

import java.net.URI;
import java.util.Objects;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.DocumentRecord;
import semo.back.service.database.pub.entity.DocumentVersion;
import semo.back.service.database.pub.repository.DocumentRecordRepository;
import semo.back.service.database.pub.repository.DocumentVersionRepository;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.document.vo.DocumentDtos;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubDocumentService {
    public static final String FEATURE_KEY = "DOCUMENT_LIBRARY";

    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final DocumentRecordRepository documents;
    private final DocumentVersionRepository versions;

    public DocumentDtos.Page list(Long clubId, String userKey, boolean operator, int page) {
        ClubAccess access = access(clubId, userKey, operator, false);
        var result = documents.findVisible(clubId, operator, page(page));

        return new DocumentDtos.Page(
                result.map(
                                document ->
                                        new DocumentDtos.Summary(
                                                document.getDocumentId(),
                                                operator
                                                        ? document.getDraftTitle()
                                                        : document.getPublishedTitle(),
                                                document.getStatusCode(),
                                                document.getPublishedVersion(),
                                                operator && document.isDraftPending(),
                                                document.getUpdatedAt()))
                        .toList(),
                page,
                result.hasNext(),
                operator && canManage(access),
                canOperate(access));
    }

    public DocumentDtos.Detail detail(
            Long clubId, String userKey, Long documentId, boolean operator) {
        ClubAccess access = access(clubId, userKey, operator, false);
        DocumentRecord document = document(clubId, documentId);

        requireVisible(document, operator);

        return detail(document, access, operator);
    }

    public DocumentDtos.Versions versions(
            Long clubId, String userKey, Long documentId, boolean operator, int page) {
        access(clubId, userKey, operator, false);

        requireVisible(document(clubId, documentId), operator);

        var result =
                versions.findByDocumentIdAndClubIdOrderByVersionNumberDesc(
                        documentId, clubId, page(page));

        return new DocumentDtos.Versions(
                result.map(
                                version ->
                                        new DocumentDtos.VersionSummary(
                                                version.getVersionNumber(),
                                                version.getTitle(),
                                                version.getCreatedAt()))
                        .toList(),
                page,
                result.hasNext());
    }

    public DocumentDtos.Version version(
            Long clubId, String userKey, Long documentId, boolean operator, int number) {
        access(clubId, userKey, operator, false);

        requireVisible(document(clubId, documentId), operator);

        DocumentVersion version = version(clubId, documentId, number);

        return new DocumentDtos.Version(
                documentId,
                number,
                version.getTitle(),
                version.getContent(),
                version.getReferenceUrl(),
                version.getPublishedByClubProfileId(),
                version.getCreatedAt());
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "문서자료실", successDetail = "문서 초안을 만들었습니다.")
    public DocumentDtos.Detail create(
            Long clubId, String userKey, DocumentDtos.DraftRequest request) {
        ClubAccess access = access(clubId, userKey, true, true);
        var draft = validate(request);
        Long actor = access.clubProfile().getClubProfileId();
        DocumentRecord document =
                documents.saveAndFlush(
                        DocumentRecord.builder()
                                .clubId(clubId)
                                .statusCode("DRAFT")
                                .draftTitle(draft.title())
                                .draftContent(draft.content())
                                .draftReferenceUrl(draft.referenceUrl())
                                .draftPending(true)
                                .createdByClubProfileId(actor)
                                .updatedByClubProfileId(actor)
                                .build());

        ClubActivityContextHolder.setSource("DOCUMENT", document.getDocumentId(), null);

        return detail(document, access, true);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "문서자료실", successDetail = "문서 초안을 저장했습니다.")
    public DocumentDtos.Detail edit(
            Long clubId, String userKey, Long documentId, DocumentDtos.DraftRequest request) {
        ClubAccess access = access(clubId, userKey, true, true);
        var draft = validate(request);
        DocumentRecord document = locked(clubId, documentId);

        requireRevision(document, request.revision());
        requireEditable(document);

        document.editDraft(
                draft.title(),
                draft.content(),
                draft.referenceUrl(),
                access.clubProfile().getClubProfileId());
        documents.flush();

        ClubActivityContextHolder.setSource("DOCUMENT", document.getDocumentId(), null);

        return detail(document, access, true);
    }

    /**
     * 문서 초안을 독립된 발행 버전으로 보존한다.
     *
     * 처리 규칙: 문서를 잠그고 revision과 미발행 변경 여부를 확인한 뒤 본문·참조 링크를 새 버전에 저장하고 활동 기록에도 버전을 남긴다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "문서자료실")
    public DocumentDtos.Detail publish(
            Long clubId, String userKey, Long documentId, DocumentDtos.ActionRequest request) {
        ClubAccess access = access(clubId, userKey, true, true);
        DocumentRecord document = locked(clubId, documentId);

        requireRevision(document, request == null ? null : request.revision());
        requireEditable(document);
        if (!document.isDraftPending()) {
            throw new SemoException.ConflictException("새로 발행할 초안이 없습니다.");
        }

        Long actor = access.clubProfile().getClubProfileId();

        versions.save(
                DocumentVersion.builder()
                        .documentId(documentId)
                        .clubId(clubId)
                        .versionNumber(document.getPublishedVersion() + 1)
                        .title(document.getDraftTitle())
                        .content(document.getDraftContent())
                        .referenceUrl(document.getDraftReferenceUrl())
                        .publishedByClubProfileId(actor)
                        .build());
        document.publish(actor);
        documents.flush();

        ClubActivityContextHolder.setDetails(
                "문서 #" + documentId + "의 " + document.getPublishedVersion() + "번째 버전을 발행했습니다.",
                "문서를 발행하지 못했습니다.");
        ClubActivityContextHolder.setSource(
                "DOCUMENT", document.getDocumentId(), document.getPublishedVersion());

        return detail(document, access, true);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "문서자료실", successDetail = "문서를 보관하여 공개를 종료했습니다.")
    public DocumentDtos.Detail archive(
            Long clubId, String userKey, Long documentId, DocumentDtos.ActionRequest request) {
        ClubAccess access = access(clubId, userKey, true, true);
        DocumentRecord document = locked(clubId, documentId);

        requireRevision(document, request == null ? null : request.revision());
        requireEditable(document);

        document.archive(access.clubProfile().getClubProfileId());
        documents.flush();

        ClubActivityContextHolder.setSource("DOCUMENT", document.getDocumentId(), null);

        return detail(document, access, true);
    }

    /**
     * 보관되지 않은 문서의 미발행 초안 수를 운영 집계용으로 반환한다.
     *
     * 처리 규칙: 모임별 초안 여부와 보관 상태를 조건으로 집계한다.
     *
     * 주의: 호출자가 문서 기능 활성 여부와 DOCUMENT_VIEW·DOCUMENT_MANAGE 권한을 먼저 제한해야 한다.
     */
    public long countPendingDrafts(Long clubId) {
        return documents.countByClubIdAndDraftPendingTrueAndStatusCodeNot(clubId, "ARCHIVED");
    }

    private ClubAccess access(Long clubId, String userKey, boolean operator, boolean manage) {
        ClubAccess access = accessResolver.requireActiveMember(clubId, userKey);

        if (!features.isFeatureEnabled(clubId, FEATURE_KEY)) {
            throw new SemoException.ForbiddenException("문서자료실 기능이 활성화되지 않았습니다.");
        }
        if (operator && !canOperate(access) || manage && !canManage(access)) {
            throw new SemoException.ForbiddenException("문서 운영 권한이 없습니다.");
        }

        return access;
    }

    private boolean canManage(ClubAccess access) {
        return permissions.hasPermission(access, ClubCapability.DOCUMENT_MANAGE);
    }

    private boolean canOperate(ClubAccess access) {
        return canManage(access) || permissions.hasPermission(access, ClubCapability.DOCUMENT_VIEW);
    }

    private DocumentRecord document(Long clubId, Long id) {
        return documents.findByDocumentIdAndClubId(id, clubId).orElseThrow(() -> missing(id));
    }

    private DocumentRecord locked(Long clubId, Long id) {
        return documents.findForUpdate(id, clubId).orElseThrow(() -> missing(id));
    }

    private SemoException.ResourceNotFoundException missing(Long id) {
        return new SemoException.ResourceNotFoundException("문서", "documentId", id);
    }

    private void requireVisible(DocumentRecord document, boolean operator) {
        if (!operator && !"PUBLISHED".equals(document.getStatusCode())) {
            throw missing(document.getDocumentId());
        }
    }

    private void requireEditable(DocumentRecord document) {
        if ("ARCHIVED".equals(document.getStatusCode())) {
            throw new SemoException.ConflictException("보관된 문서는 변경할 수 없습니다.");
        }
    }

    private void requireRevision(DocumentRecord document, Long revision) {
        if (revision == null || !Objects.equals(document.getRevision(), revision)) {
            throw new SemoException.ConflictException("문서가 변경되었습니다. 최신 내용을 확인한 뒤 다시 시도해주세요.");
        }
    }

    private DocumentVersion version(Long clubId, Long id, int number) {
        return versions.findByDocumentIdAndClubIdAndVersionNumber(id, clubId, number)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "문서 버전", "versionNumber", number));
    }

    private DocumentDtos.Detail detail(
            DocumentRecord document, ClubAccess access, boolean operator) {
        DocumentVersion published =
                !operator
                        ? version(
                                document.getClubId(),
                                document.getDocumentId(),
                                document.getPublishedVersion())
                        : null;

        return new DocumentDtos.Detail(
                document.getDocumentId(),
                operator ? document.getDraftTitle() : published.getTitle(),
                operator ? document.getDraftContent() : published.getContent(),
                operator ? document.getDraftReferenceUrl() : published.getReferenceUrl(),
                document.getStatusCode(),
                document.getPublishedVersion(),
                operator && document.isDraftPending(),
                operator ? document.getRevision() : null,
                operator && canManage(access),
                canOperate(access));
    }

    private DocumentDtos.DraftRequest validate(DocumentDtos.DraftRequest request) {
        if (request == null) {
            throw new SemoException.ValidationException("문서 내용을 입력해주세요.");
        }

        String title = required(request.title(), 200, "제목");
        String content = required(request.content(), 20000, "본문");
        String url =
                request.referenceUrl() == null || request.referenceUrl().isBlank()
                        ? null
                        : request.referenceUrl().trim();

        if (url != null) {
            try {
                URI uri = URI.create(url);

                if (url.length() > 1000
                        || !"https".equalsIgnoreCase(uri.getScheme())
                        || uri.getHost() == null
                        || uri.getUserInfo() != null) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException error) {
                throw new SemoException.ValidationException(
                        "참조 링크는 계정 정보가 없는 올바른 HTTPS 주소로 입력해주세요.");
            }
        }

        return new DocumentDtos.DraftRequest(title, content, url, request.revision());
    }

    private String required(String value, int max, String label) {
        if (value == null || value.isBlank() || value.trim().length() > max) {
            throw new SemoException.ValidationException(label + "은 1~" + max + "자로 입력해주세요.");
        }

        return value.trim();
    }

    private PageRequest page(int page) {
        if (page < 0 || page > 10000) {
            throw new SemoException.ValidationException("페이지 번호가 올바르지 않습니다.");
        }

        return PageRequest.of(page, 20);
    }
}
