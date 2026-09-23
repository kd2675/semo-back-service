package semo.back.service.feature.attachment.biz;

import java.io.OutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import semo.back.service.common.exception.SemoException;
import semo.back.service.common.util.AttachmentFinalizeClient;
import semo.back.service.common.util.AttachmentFinalizeClient.FinalizedAttachment;
import semo.back.service.database.pub.entity.ResourceAttachment;
import semo.back.service.database.pub.repository.ResourceAttachmentRepository;
import semo.back.service.feature.attachment.vo.CreateResourceAttachmentRequest;
import semo.back.service.feature.attachment.vo.DeleteResourceAttachmentResponse;
import semo.back.service.feature.attachment.vo.ResourceAttachmentResponse;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ResourceAttachmentService {
    private static final Logger logger = LoggerFactory.getLogger(ResourceAttachmentService.class);
    private static final int MAX_ATTACHMENTS_PER_RESOURCE = 10;
    private static final DateTimeFormatter DATE_TIME_FORMATTER =
            DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final ClubAccessResolver clubAccessResolver;
    private final ResourceAttachmentPolicy resourceAttachmentPolicy;
    private final ResourceAttachmentRepository resourceAttachmentRepository;
    private final AttachmentFinalizeClient attachmentFinalizeClient;

    public List<ResourceAttachmentResponse> getAttachments(
            Long clubId, String userKey, String requestedResourceType, Long resourceId) {
        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        String resourceType = normalizeResourceType(requestedResourceType);

        requireResourceId(resourceId);

        resourceAttachmentPolicy.requireCanView(access, resourceType, resourceId);

        return resourceAttachmentRepository
                .findByClubIdAndResourceTypeAndResourceIdAndDeletedFalseOrderByResourceAttachmentIdAsc(
                        clubId, resourceType, resourceId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * 임시 파일을 확정하고 권한이 검증된 원본에 첨부로 등록한다.
     *
     * 처리 규칙: 예상 확정 경로로 재시도를 식별하고 원본 수정 권한·첨부 수 제한을 확인한 뒤 파일 확정과 DB 저장의 보상 처리를 연결한다.
     *
     * 주의: 같은 파일 재요청은 같은 원본과 권한을 재검사하며 새로 확정한 파일만 실패 시 정리 대상으로 삼는다.
     */
    @Transactional(transactionManager = "pubTransactionManager")
    public ResourceAttachmentResponse createAttachment(
            Long clubId, String userKey, CreateResourceAttachmentRequest request) {
        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        String resourceType = normalizeResourceType(request.resourceType());
        Long resourceId = requireResourceId(request.resourceId());
        String originalFileName = normalizeOriginalFileName(request.originalFileName());
        String targetDir =
                "semo/attachments/"
                        + resourceType.toLowerCase(Locale.ROOT).replace('_', '-')
                        + "/"
                        + resourceId;
        String predictedFinalFileName = predictFinalFileName(request.tempFileName(), targetDir);
        ResourceAttachment retriedAttachment =
                resourceAttachmentRepository
                        .findByFileNameAndDeletedFalse(predictedFinalFileName)
                        .orElse(null);

        if (retriedAttachment != null) {
            resourceAttachmentPolicy.requireCanView(access, resourceType, resourceId);

            return requireSameAttachmentTarget(
                    retriedAttachment, clubId, resourceType, resourceId, access);
        }

        String visibilityScope =
                resourceAttachmentPolicy.requireCanAttachForUpdate(
                        access, resourceType, resourceId);
        long attachmentCount =
                resourceAttachmentRepository
                        .countByClubIdAndResourceTypeAndResourceIdAndDeletedFalse(
                                clubId, resourceType, resourceId);

        if (attachmentCount
                >= ("ALBUM_PHOTO".equals(resourceType) ? 1 : MAX_ATTACHMENTS_PER_RESOURCE)) {
            throw new SemoException.ValidationException(
                    "ALBUM_PHOTO".equals(resourceType)
                            ? "이미 사진 파일이 등록되었습니다."
                            : "한 항목에는 첨부파일을 최대 10개까지 등록할 수 있습니다.");
        }

        FinalizedAttachment finalized =
                attachmentFinalizeClient.finalizeAttachment(
                        request.tempFileName(), targetDir, request.uploadToken());
        boolean lifecycleRegistered =
                finalized.newlyFinalized()
                        && registerFinalizedAttachmentLifecycle(finalized.fileName());
        ResourceAttachment existing =
                resourceAttachmentRepository
                        .findByFileNameAndDeletedFalse(finalized.fileName())
                        .orElse(null);

        if (existing != null) {
            confirmImmediatelyWhenUnmanaged(finalized, lifecycleRegistered);

            return requireSameAttachmentTarget(existing, clubId, resourceType, resourceId, access);
        }

        try {
            if (java.util.Set.of("ALBUM_PHOTO", "MARKET_ITEM").contains(resourceType)
                    && !java.util.Set.of("image/jpeg", "image/png")
                            .contains(finalized.contentType())) {
                throw new SemoException.ValidationException("사진 첨부에는 JPG·PNG만 등록할 수 있습니다.");
            }

            ResourceAttachment saved =
                    resourceAttachmentRepository.saveAndFlush(
                            ResourceAttachment.builder()
                                    .clubId(clubId)
                                    .resourceType(resourceType)
                                    .resourceId(resourceId)
                                    .uploaderClubProfileId(access.clubProfile().getClubProfileId())
                                    .fileName(finalized.fileName())
                                    .originalFileName(originalFileName)
                                    .contentType(finalized.contentType())
                                    .sizeBytes(finalized.sizeBytes())
                                    .visibilityScope(visibilityScope)
                                    .deleted(false)
                                    .deletedByClubProfileId(null)
                                    .deletedAt(null)
                                    .build());

            confirmImmediatelyWhenUnmanaged(finalized, lifecycleRegistered);

            return toResponse(saved);
        } catch (RuntimeException exception) {
            if (finalized.newlyFinalized() && !lifecycleRegistered) {
                deleteFinalizedAttachmentSafely(finalized.fileName());
            }

            throw exception;
        }
    }

    /**
     * 현재 원본 열람 권한을 확인한 뒤 첨부 다운로드 정보를 준비한다.
     *
     * 처리 규칙: 활성 멤버와 첨부의 모임 소속·삭제 여부를 검사하고 연결된 원본의 열람 정책도 다시 적용한다.
     *
     * 주의: 첨부 등록 당시의 공개 범위만 믿고 파일을 제공하지 않는다.
     */
    public AttachmentDownload prepareAttachmentDownload(
            Long clubId, Long attachmentId, String userKey) {
        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        ResourceAttachment attachment =
                resourceAttachmentRepository
                        .findByResourceAttachmentIdAndClubIdAndDeletedFalse(attachmentId, clubId)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "ResourceAttachment",
                                                "attachmentId",
                                                attachmentId));

        resourceAttachmentPolicy.requireCanView(
                access, attachment.getResourceType(), attachment.getResourceId());

        return new AttachmentDownload(
                attachment.getFileName(),
                attachment.getOriginalFileName(),
                attachment.getContentType(),
                attachment.getSizeBytes());
    }

    public AttachmentDownload preparePreviewDownload(
            Long clubId, Long attachmentId, String userKey) {
        var download = prepareAttachmentDownload(clubId, attachmentId, userKey);

        requirePreview(download);

        return download;
    }

    private void requirePreview(AttachmentDownload download) {
        if (!(download.fileName().startsWith("semo/attachments/album-photo/")
                        || download.fileName().startsWith("semo/attachments/market-item/"))
                || !java.util.Set.of("image/jpeg", "image/png").contains(download.contentType())) {
            throw new SemoException.ValidationException("활동 앨범과 장터 사진만 미리 볼 수 있습니다.");
        }
    }

    public byte[] readPreview(AttachmentDownload download) {
        requirePreview(download);

        return attachmentFinalizeClient.readPreview(download.fileName());
    }

    public void writeAttachment(AttachmentDownload download, OutputStream outputStream) {
        long transferred =
                attachmentFinalizeClient.writeAttachment(download.fileName(), outputStream);

        if (transferred != download.sizeBytes()) {
            throw new SemoException.ValidationException("저장된 첨부파일 크기가 등록 정보와 일치하지 않습니다.");
        }
    }

    /**
     * 첨부의 삭제 권한을 확인하고 논리 삭제한다.
     *
     * 처리 규칙: 삭제자와 시각을 원장에 기록하며 물리 파일은 이 경로에서 제거하지 않는다.
     */
    @Transactional(transactionManager = "pubTransactionManager")
    public DeleteResourceAttachmentResponse deleteAttachment(
            Long clubId, Long attachmentId, String userKey) {
        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        ResourceAttachment attachment =
                resourceAttachmentRepository
                        .findByResourceAttachmentIdAndClubIdAndDeletedFalse(attachmentId, clubId)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "ResourceAttachment",
                                                "attachmentId",
                                                attachmentId));

        resourceAttachmentPolicy.requireCanDelete(access, attachment);
        attachment.markDeleted(access.clubProfile().getClubProfileId(), LocalDateTime.now());
        resourceAttachmentRepository.save(attachment);

        return new DeleteResourceAttachmentResponse(attachmentId, true);
    }

    private String normalizeResourceType(String resourceType) {
        if (resourceType == null || resourceType.isBlank()) {
            throw new SemoException.ValidationException("첨부 대상 유형은 필수입니다.");
        }

        return resourceType.trim().toUpperCase(Locale.ROOT);
    }

    private Long requireResourceId(Long resourceId) {
        if (resourceId == null || resourceId < 1) {
            throw new SemoException.ValidationException("첨부 대상 ID가 올바르지 않습니다.");
        }

        return resourceId;
    }

    private String normalizeOriginalFileName(String originalFileName) {
        if (originalFileName == null || originalFileName.isBlank()) {
            throw new SemoException.ValidationException("원본 파일명은 필수입니다.");
        }

        String normalized = originalFileName.trim().replace('\\', '/');
        int slashIndex = normalized.lastIndexOf('/');
        String baseName = slashIndex >= 0 ? normalized.substring(slashIndex + 1) : normalized;

        if (baseName.isBlank()
                || baseName.length() > 255
                || baseName.contains("\r")
                || baseName.contains("\n")) {
            throw new SemoException.ValidationException("원본 파일명이 올바르지 않습니다.");
        }

        return baseName;
    }

    private String predictFinalFileName(String tempFileName, String targetDir) {
        if (tempFileName == null || tempFileName.isBlank()) {
            throw new SemoException.ValidationException("임시 파일 경로는 필수입니다.");
        }

        String normalized = tempFileName.trim().replace('\\', '/');
        String prefix = "temp/files/";

        if (!normalized.startsWith(prefix)
                || normalized.contains("../")
                || normalized.endsWith("/")) {
            throw new SemoException.ValidationException("첨부파일 임시 경로가 올바르지 않습니다.");
        }

        return targetDir + "/" + normalized.substring(prefix.length());
    }

    private ResourceAttachmentResponse requireSameAttachmentTarget(
            ResourceAttachment attachment,
            Long clubId,
            String resourceType,
            Long resourceId,
            ClubAccessResolver.ClubAccess access) {
        if (attachment.getClubId().equals(clubId)
                && attachment.getResourceType().equals(resourceType)
                && attachment.getResourceId().equals(resourceId)
                && attachment
                        .getUploaderClubProfileId()
                        .equals(access.clubProfile().getClubProfileId())) {
            return toResponse(attachment);
        }

        throw new SemoException.ConflictException("이미 다른 항목에 등록된 첨부파일입니다.");
    }

    private ResourceAttachmentResponse toResponse(ResourceAttachment attachment) {
        return new ResourceAttachmentResponse(
                attachment.getResourceAttachmentId(),
                attachment.getClubId(),
                attachment.getResourceType(),
                attachment.getResourceId(),
                attachment.getUploaderClubProfileId(),
                attachment.getOriginalFileName(),
                attachment.getContentType(),
                attachment.getSizeBytes(),
                attachment.getVisibilityScope(),
                "/api/semo/v1/clubs/"
                        + attachment.getClubId()
                        + "/attachments/"
                        + attachment.getResourceAttachmentId()
                        + "/download",
                attachment.getCreateDate() == null
                        ? null
                        : DATE_TIME_FORMATTER.format(attachment.getCreateDate()));
    }

    /**
     * 파일 확정의 후속 처리를 DB 트랜잭션 완료 결과에 연결한다.
     *
     * 처리 규칙: 커밋이면 확정 표식을 확인하고 그 외 종료 결과는 확정 파일을 보상 삭제하며 동기화가 없으면 등록 실패를 반환한다.
     *
     * 주의: 동기화가 없는 호출 경로는 반환값을 보고 즉시 확인·실패 보상을 직접 수행해야 한다.
     */
    private boolean registerFinalizedAttachmentLifecycle(String fileName) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return false;
        }

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status == TransactionSynchronization.STATUS_COMMITTED) {
                            confirmFinalizedAttachmentSafely(fileName);
                        } else {
                            deleteFinalizedAttachmentSafely(fileName);
                        }
                    }
                });

        return true;
    }

    private void confirmImmediatelyWhenUnmanaged(
            FinalizedAttachment finalized, boolean lifecycleRegistered) {
        if (finalized.newlyFinalized() && !lifecycleRegistered) {
            attachmentFinalizeClient.confirmFinalizedAttachment(finalized.fileName());
        }
    }

    private void confirmFinalizedAttachmentSafely(String fileName) {
        try {
            attachmentFinalizeClient.confirmFinalizedAttachment(fileName);
        } catch (RuntimeException exception) {
            logger.warn(
                    "Failed to confirm finalized attachment. Reconciliation will retry: {}",
                    fileName,
                    exception);
        }
    }

    private void deleteFinalizedAttachmentSafely(String fileName) {
        try {
            attachmentFinalizeClient.deleteFinalizedAttachment(fileName);
        } catch (RuntimeException exception) {
            logger.warn(
                    "Failed to remove rolled-back attachment. Reconciliation will retry: {}",
                    fileName,
                    exception);
        }
    }

    public record AttachmentDownload(
            String fileName, String originalFileName, String contentType, long sizeBytes) {}
}
