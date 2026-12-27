package com.odolog.app.user;

import com.odolog.app.user.domain.SocialProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** 진짜 네이버 없이 주고받는 모양만 */
@ExtendWith(OutputCaptureExtension.class)
class NaverClientTest {

    private static final String REDIRECT_URI = "http://localhost:8080/api/auth/naver/callback";

    private MockRestServiceServer naver;
    private NaverClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        naver = MockRestServiceServer.bindTo(builder).build();
        client = new NaverClient(builder, "my-id", "my-secret", REDIRECT_URI);
    }

    @Test
    @DisplayName("로그인 화면 주소: 돌아올 주소와 state 를 인코딩한다")
    void authorizeUri() {
        assertThat(client.authorizeUri("a+b&c").toString()).isEqualTo(
                "https://nid.naver.com/oauth2.0/authorize?response_type=code&client_id=my-id"
                        + "&redirect_uri=http%3A%2F%2Flocalhost%3A8080%2Fapi%2Fauth%2Fnaver%2Fcallback&state=a%2Bb%26c");
    }

    @Test
    @DisplayName("코드와 state 를 내고 받은 토큰으로 회원번호와 주소를 읽는다")
    void profile() {
        naver.expect(requestTo(NaverClient.TOKEN_URL)).andExpect(method(HttpMethod.POST))
                .andExpect(content().formDataContains(Map.of("grant_type", "authorization_code", "client_id", "my-id",
                        "client_secret", "my-secret", "code", "the-code", "state", "the-state")))
                .andRespond(json("{\"access_token\":\"t\",\"token_type\":\"bearer\",\"expires_in\":\"3600\"}"));
        naver.expect(requestTo(NaverClient.USER_URL)).andExpect(header("Authorization", "Bearer t"))
                .andRespond(json("{\"resultcode\":\"00\",\"message\":\"success\","
                        + "\"response\":{\"id\":\"AbC-1_x\",\"email\":\"minsu@naver.com\"}}"));

        assertThat(client.fetchProfile("the-code", "the-state"))
                .contains(new SocialProfile(SocialProvider.NAVER, "AbC-1_x", "minsu@naver.com"));
        naver.verify();
    }

    @ParameterizedTest
    @CsvSource({
            "Minsu@Naver.com, true",
            // 연락처로 적어 둔 다른 메일
            "minsu@gmail.com, false",
            "minsu@notnaver.com, false",
            "minsu@mail.naver.com, false",
            "minsu@naver.com.evil.com, false",
    })
    @DisplayName("네이버가 만들어 준 주소만 믿고, 나머지는 주소 없음으로")
    void trustsOnlyNaverMail(String email, boolean trusted) {
        respond("{\"response\":{\"id\":\"1\",\"email\":\"" + email + "\"}}");
        assertThat(client.fetchProfile("c", "s"))
                .contains(new SocialProfile(SocialProvider.NAVER, "1", trusted ? email : null));
    }

    @Test
    @DisplayName("이메일 제공에 동의하지 않아도 회원번호는 확인된 것")
    void withoutEmail() {
        respond("{\"response\":{\"id\":\"1\"}}");
        assertThat(client.fetchProfile("c", "s")).contains(new SocialProfile(SocialProvider.NAVER, "1", null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"response\":null}", "{\"response\":{}}", "{\"response\":{\"id\":\" \"}}",
            "{\"resultcode\":\"024\",\"message\":\"Authentication failed\"}", "not json"})
    @DisplayName("회원번호가 없는 답이면 실패")
    void withoutId(String body) {
        respond(body);
        assertThat(client.fetchProfile("c", "s")).isEmpty();
    }

    @Test
    @DisplayName("오류가 200 으로 와도, 장애여도 실패이고, 로그에 코드가 섞인 설명은 남지 않는다")
    void failures(CapturedOutput output) {
        naver.expect(requestTo(NaverClient.TOKEN_URL)).andRespond(
                json("{\"error\":\"invalid_request\",\"error_description\":\"secret-code-1234\"}"));
        assertThat(client.fetchProfile("c", "s")).isEmpty();
        assertThat(output).contains("invalid_request").doesNotContain("secret-code-1234");

        naver.reset();
        naver.expect(requestTo(NaverClient.TOKEN_URL)).andRespond(
                json("{\"error\":\"invalid_request\",\"error_description\":\"no valid data in session\"}"));
        assertThat(client.fetchProfile("c", "s")).isEmpty();
        assertThat(output).contains("invalid_request - no valid data in session");

        naver.reset();
        naver.expect(requestTo(NaverClient.TOKEN_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertThat(client.fetchProfile("c", "s")).isEmpty();

        naver.reset();
        naver.expect(requestTo(NaverClient.TOKEN_URL)).andRespond(withException(new IOException("timeout")));
        assertThat(client.fetchProfile("c", "s")).isEmpty();
    }

    @Test
    @DisplayName("키가 하나라도 비면 꺼진다")
    void enabled() {
        assertThat(client.isEnabled()).isTrue();
        assertThat(new NaverClient(RestClient.builder(), "", "s", REDIRECT_URI).isEnabled()).isFalse();
        assertThat(new NaverClient(RestClient.builder(), "i", " ", REDIRECT_URI).isEnabled()).isFalse();
    }

    private void respond(String userBody) {
        naver.expect(requestTo(NaverClient.TOKEN_URL)).andRespond(json("{\"access_token\":\"t\"}"));
        naver.expect(requestTo(NaverClient.USER_URL)).andRespond(json(userBody));
    }

    private static org.springframework.test.web.client.response.DefaultResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }
}
