package semo.back.service.common.util;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import semo.back.service.common.exception.SemoException;

@Component
public class ImageFinalizeClient {
    private final RestClient restClient;

    public ImageFinalizeClient(
            @Value("${integration.image.base-url:http://localhost:20380}") String imageBaseUrl,
            @Value("${integration.image.internal-token}") String internalToken,
            @Value("${integration.image.connect-timeout:3s}") Duration connectTimeout,
            @Value("${integration.image.read-timeout:15s}") Duration readTimeout) {
        if (internalToken == null || internalToken.isBlank()) {
            throw new IllegalStateException("integration.image.internal-token must be configured");
        }

        var factory = new SimpleClientHttpRequestFactory();

        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.restClient =
                RestClient.builder()
                        .baseUrl(imageBaseUrl)
                        .requestFactory(factory)
                        .defaultHeader("X-Internal-File-Token", internalToken)
                        .build();
    }

    /**
     * 인증된 이미지 서버에 임시 사진의 최종 저장을 요청한다.
     *
     * 처리 규칙: 내부 토큰과 연결·응답 제한 시간을 적용하고 확정된 파일 응답만 반환한다.
     */
    public FinalizedImage finalizeImage(String fileName, String targetDir) {
        try {
            FinalizedImage response =
                    restClient
                            .post()
                            .uri("/files/finalize")
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(new FinalizeImageRequest(fileName, targetDir))
                            .retrieve()
                            .body(FinalizedImage.class);

            if (response == null
                    || response.fileName() == null
                    || response.fileName().isBlank()
                    || response.temporary()) {
                throw new SemoException.ValidationException("이미지 확정 응답이 올바르지 않습니다.");
            }

            return response;
        } catch (SemoException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new SemoException.ValidationException("포토 서버 이미지 확정에 실패했습니다.");
        }
    }

    private record FinalizeImageRequest(String fileName, String targetDir) {}

    public record FinalizedImage(
            String fileName,
            String originalFileName,
            String imageUrl,
            String thumbnailUrl,
            boolean temporary) {}
}
