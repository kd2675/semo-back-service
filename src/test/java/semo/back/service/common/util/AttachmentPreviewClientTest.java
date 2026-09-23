package semo.back.service.common.util;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import semo.back.service.common.exception.GlobalExceptionHandler;
import semo.back.service.common.exception.SemoException;

import static org.assertj.core.api.Assertions.*;

class AttachmentPreviewClientTest {
    @Test
    void readPreview_serverBusy_preservesRetryableCommonError() throws Exception {
        withServer(
                503,
                new byte[] {1},
                client -> {
                    assertThatThrownBy(
                                    () ->
                                            client.readPreview(
                                                    "semo/attachments/album-photo/1/photo.jpg"))
                            .isInstanceOfSatisfying(
                                    SemoException.class,
                                    exception ->
                                            assertThat(
                                                            new GlobalExceptionHandler()
                                                                    .handleGeneralException(
                                                                            exception)
                                                                    .getStatusCode()
                                                                    .value())
                                                    .isEqualTo(502));
                });
    }

    @Test
    void readPreview_validJpeg_usesInternalAuthentication() throws Exception {
        var token = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] photo = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0};

        server.createContext(
                "/internal/files/preview",
                exchange -> {
                    token.set(exchange.getRequestHeaders().getFirst("X-Internal-File-Token"));
                    exchange.sendResponseHeaders(200, photo.length);

                    try (var output = exchange.getResponseBody()) {
                        output.write(photo);
                    }
                });
        server.start();

        try {
            var client =
                    new AttachmentFinalizeClient(
                            "http://127.0.0.1:" + server.getAddress().getPort(), "fixture-token");

            assertThat(client.readPreview("semo/attachments/album-photo/1/photo.jpg"))
                    .isEqualTo(photo);
            assertThat(token.get()).isEqualTo("fixture-token");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void readPreview_invalidSuccessBody_rejectsBeforeSendingImage() throws Exception {
        withServer(
                200,
                "not-an-image".getBytes(),
                client ->
                        assertThatThrownBy(() -> client.readPreview("photo.jpg"))
                                .isInstanceOf(SemoException.class));
    }

    @Test
    void readPreview_oversizedBody_rejectsUnboundedBuffering() throws Exception {
        withServer(
                200,
                new byte[2 * 1024 * 1024 + 1],
                client ->
                        assertThatThrownBy(() -> client.readPreview("photo.jpg"))
                                .isInstanceOf(SemoException.class));
    }

    private void withServer(
            int status,
            byte[] body,
            java.util.function.Consumer<AttachmentFinalizeClient> assertion)
            throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext(
                "/internal/files/preview",
                exchange -> {
                    exchange.sendResponseHeaders(status, body.length);

                    try (var output = exchange.getResponseBody()) {
                        output.write(body);
                    }
                });
        server.start();

        try {
            assertion.accept(
                    new AttachmentFinalizeClient(
                            "http://127.0.0.1:" + server.getAddress().getPort(), "fixture-token"));
        } finally {
            server.stop(0);
        }
    }
}
