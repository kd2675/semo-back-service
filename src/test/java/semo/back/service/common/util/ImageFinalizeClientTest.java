package semo.back.service.common.util;

import static org.assertj.core.api.Assertions.*;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

class ImageFinalizeClientTest {
    @Test
    void finalizeImage_sendsInternalTokenToImageServer() throws Exception {
        var header = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext(
                "/files/finalize",
                exchange -> {
                    header.set(exchange.getRequestHeaders().getFirst("X-Internal-File-Token"));
                    exchange.getRequestBody().readAllBytes();

                    byte[] data =
                            "{\"fileName\":\"semo/clubs/photo.png\",\"temporary\":false}"
                                    .getBytes(StandardCharsets.UTF_8);

                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, data.length);

                    try (var out = exchange.getResponseBody()) {
                        out.write(data);
                    }
                });
        server.start();

        try {
            var client =
                    new ImageFinalizeClient(
                            "http://127.0.0.1:" + server.getAddress().getPort(),
                            "fixture-internal-token",
                            Duration.ofSeconds(2),
                            Duration.ofSeconds(2));

            client.finalizeImage("temp/photo.png", "semo/clubs");

            assertThat(header.get()).isEqualTo("fixture-internal-token");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void constructor_emptyInternalToken_failsBeforeMakingRequests() {
        assertThatThrownBy(
                        () ->
                                new ImageFinalizeClient(
                                        "http://127.0.0.1:1",
                                        "",
                                        Duration.ofSeconds(1),
                                        Duration.ofSeconds(1)))
                .isInstanceOf(IllegalStateException.class);
    }
}
