package com.odolog.app.user;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** 가짜 서버가 아니라 진짜 연결로 나가는 모양. MockRestServiceServer 는 이 층을 건너뜀 */
class SocialHttpTest {

    @Test
    @DisplayName("폼을 보낼 때 본문 길이를 알린다. 네이버는 길이가 없으면 본문을 읽지 않음")
    void sendsContentLength() throws Exception {
        AtomicReference<String> length = new AtomicReference<>();
        AtomicReference<String> body = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            length.set(exchange.getRequestHeaders().getFirst("Content-Length"));
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        try {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("code", "a b");
            SocialHttp.builder().build().post()
                    .uri("http://127.0.0.1:" + server.getAddress().getPort() + "/")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().toBodilessEntity();
        } finally {
            server.stop(0);
        }
        assertThat(body.get()).isEqualTo("code=a+b");
        assertThat(length.get()).isEqualTo("8");
    }
}
