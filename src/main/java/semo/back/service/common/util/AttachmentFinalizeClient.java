package semo.back.service.common.util;

import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import semo.back.service.common.exception.SemoException;

import web.common.core.response.base.vo.Code;

@Component
public class AttachmentFinalizeClient {
    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-File-Token";

    private final RestClient restClient;
    private final String internalToken;

    public AttachmentFinalizeClient(
            @Value("${integration.image.base-url:http://localhost:20380}") String imageBaseUrl,
            @Value("${integration.image.internal-token}") String internalToken) {
        if (internalToken == null || internalToken.isBlank()) {
            throw new IllegalStateException("integration.image.internal-token must be configured");
        }

        var requestFactory = new SimpleClientHttpRequestFactory();

        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(15));
        this.restClient =
                RestClient.builder().baseUrl(imageBaseUrl).requestFactory(requestFactory).build();
        this.internalToken = internalToken;
    }

    public FinalizedAttachment finalizeAttachment(
            String fileName, String targetDir, String uploadToken) {
        try {
            FinalizedAttachment response =
                    restClient
                            .post()
                            .uri("/files/finalize-attachment")
                            .header(INTERNAL_TOKEN_HEADER, internalToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(new FinalizeAttachmentRequest(fileName, targetDir, uploadToken))
                            .retrieve()
                            .body(FinalizedAttachment.class);

            if (response == null
                    || response.fileName() == null
                    || response.fileName().isBlank()
                    || response.contentType() == null
                    || response.contentType().isBlank()
                    || response.sizeBytes() < 1
                    || response.temporary()) {
                throw new SemoException.ValidationException("첨부파일 확정 응답이 올바르지 않습니다.");
            }

            return response;
        } catch (SemoException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new SemoException.ValidationException("파일 서버 첨부파일 확정에 실패했습니다.");
        }
    }

    public void confirmFinalizedAttachment(String fileName) {
        executeLifecycleRequest("/internal/files/confirm-attachment", fileName, "확정");
    }

    public void deleteFinalizedAttachment(String fileName) {
        try {
            restClient
                    .delete()
                    .uri(
                            uriBuilder ->
                                    uriBuilder
                                            .path("/internal/files/finalized-attachment")
                                            .queryParam("fileName", fileName)
                                            .build())
                    .header(INTERNAL_TOKEN_HEADER, internalToken)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception exception) {
            throw new SemoException.ValidationException("고아 첨부파일 정리에 실패했습니다.");
        }
    }

    public List<PendingFinalizedAttachment> getPendingFinalizedAttachments() {
        try {
            PendingFinalizedAttachment[] response =
                    restClient
                            .get()
                            .uri("/internal/files/pending-attachments")
                            .header(INTERNAL_TOKEN_HEADER, internalToken)
                            .retrieve()
                            .body(PendingFinalizedAttachment[].class);

            return response == null ? List.of() : Arrays.asList(response);
        } catch (Exception exception) {
            throw new SemoException.ValidationException("고아 첨부파일 목록 조회에 실패했습니다.");
        }
    }

    public long writeAttachment(String fileName, OutputStream outputStream) {
        return writeFile(fileName, outputStream, false);
    }

    /** 작은 미리보기를 먼저 확보해 응답 시작 전에 이미지 서버 장애를 전달한다. */
    public byte[] readPreview(String fileName) {
        try {
            byte[] data =
                    restClient
                            .get()
                            .uri(
                                    builder ->
                                            builder.path("/internal/files/preview")
                                                    .queryParam("fileName", fileName)
                                                    .build())
                            .header(INTERNAL_TOKEN_HEADER, internalToken)
                            .exchange(
                                    (request, response) -> {
                                        if (response.getStatusCode().is5xxServerError()
                                                || response.getStatusCode().value() == 429) {
                                            throw new SemoException(
                                                    Code.BAD_GATEWAY,
                                                    "사진 서버가 혼잡합니다. 잠시 후 다시 시도해주세요.");
                                        }
                                        if (response.getStatusCode().isError()) {
                                            throw new SemoException.ValidationException(
                                                    "사진 미리보기를 불러올 수 없습니다.");
                                        }

                                        try (var input = response.getBody()) {
                                            return input.readNBytes(2 * 1024 * 1024 + 1);
                                        }
                                    });

            if (data == null
                    || data.length < 3
                    || data.length > 2 * 1024 * 1024
                    || data[0] != (byte) 0xff
                    || data[1] != (byte) 0xd8
                    || data[2] != (byte) 0xff) {
                throw new SemoException(Code.BAD_GATEWAY, "사진 서버의 미리보기 응답이 올바르지 않습니다.");
            }

            return data;
        } catch (SemoException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new SemoException(Code.BAD_GATEWAY, "사진 서버에 연결하지 못했습니다. 잠시 후 다시 시도해주세요.");
        }
    }

    private long writeFile(String fileName, OutputStream outputStream, boolean preview) {
        try {
            Long transferred =
                    restClient
                            .get()
                            .uri(
                                    uriBuilder ->
                                            uriBuilder
                                                    .path(
                                                            preview
                                                                    ? "/internal/files/preview"
                                                                    : "/internal/files/content")
                                                    .queryParam("fileName", fileName)
                                                    .build())
                            .header(INTERNAL_TOKEN_HEADER, internalToken)
                            .exchange(
                                    (request, response) ->
                                            transferResponse(
                                                    response.getStatusCode(),
                                                    response.getBody(),
                                                    outputStream));

            if (transferred == null || transferred < 1) {
                throw new SemoException.ValidationException("첨부파일 내용이 비어 있습니다.");
            }

            return transferred;
        } catch (SemoException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new SemoException.ValidationException("첨부파일 다운로드에 실패했습니다.");
        }
    }

    private long transferResponse(
            HttpStatusCode statusCode, java.io.InputStream inputStream, OutputStream outputStream)
            throws IOException {
        if (statusCode.isError()) {
            throw new SemoException.ValidationException("파일 서버가 첨부파일 다운로드를 거부했습니다.");
        }

        try (inputStream) {
            return inputStream.transferTo(outputStream);
        }
    }

    private void executeLifecycleRequest(String path, String fileName, String action) {
        try {
            restClient
                    .post()
                    .uri(path)
                    .header(INTERNAL_TOKEN_HEADER, internalToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new FinalizeAttachmentRequest(fileName, null, null))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception exception) {
            throw new SemoException.ValidationException("첨부파일 " + action + " 처리에 실패했습니다.");
        }
    }

    private record FinalizeAttachmentRequest(
            String fileName, String targetDir, String uploadToken) {}

    public record FinalizedAttachment(
            String fileName,
            String originalFileName,
            String contentType,
            long sizeBytes,
            String downloadUrl,
            String uploadToken,
            boolean temporary,
            boolean newlyFinalized) {}

    public record PendingFinalizedAttachment(String fileName, LocalDateTime finalizedAt) {}
}
