package com.odolog.app.user;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.odolog.app.user.domain.SocialProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Locale;
import java.util.Optional;

/**
 * 네이버 로그인 서버와의 통신. 로그인 화면 주소, 인가 코드 → 회원번호·이메일
 * 받은 토큰은 저장하지 않음. 누구인지 한 번 확인하는 데만 씀
 */
@Component
public class NaverClient implements SocialClient {

    private static final Logger log = LoggerFactory.getLogger(NaverClient.class);

    static final String AUTHORIZE_URL = "https://nid.naver.com/oauth2.0/authorize";
    static final String TOKEN_URL = "https://nid.naver.com/oauth2.0/token";
    static final String USER_URL = "https://openapi.naver.com/v1/nid/me";

    private final RestClient restClient;
    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;

    @Autowired
    public NaverClient(@Value("${odolog.naver.client-id}") String clientId,
                       @Value("${odolog.naver.client-secret}") String clientSecret,
                       @Value("${odolog.naver.redirect-uri}") String redirectUri) {
        this(SocialHttp.builder(), clientId, clientSecret, redirectUri);
    }

    /** 테스트가 가짜 네이버를 끼우는 자리 */
    NaverClient(RestClient.Builder builder, String clientId, String clientSecret, String redirectUri) {
        this.restClient = builder.build();
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.redirectUri = redirectUri;
    }

    @Override
    public boolean isEnabled() {
        return !clientId.isBlank() && !clientSecret.isBlank();
    }

    /** 무엇을 받을지는 주소가 아니라 네이버 개발자센터의 제공 정보 설정이 정함 */
    @Override
    public URI authorizeUri(String state) {
        return UriComponentsBuilder.fromUriString(AUTHORIZE_URL)
                .queryParam("response_type", "code")
                .queryParam("client_id", "{clientId}")
                .queryParam("redirect_uri", "{redirectUri}")
                .queryParam("state", "{state}")
                .encode()
                .buildAndExpand(clientId, redirectUri, state)
                .toUri();
    }

    @Override
    public Optional<SocialProfile> fetchProfile(String code, String state) {
        try {
            TokenResponse token = requestToken(code, state);
            if (token == null || token.accessToken() == null) {
                // 쓴 코드 같은 실패가 200 으로 와도 여기서 걸림
                log.warn("네이버 토큰 응답에 access_token 없음: {}", reason(token));
                return Optional.empty();
            }
            UserResponse user = requestUser(token.accessToken());
            Member member = user == null ? null : user.member();
            if (member == null || member.id() == null || member.id().isBlank()) {
                log.warn("네이버 사용자 응답에 id 없음");
                return Optional.empty();
            }
            return Optional.of(new SocialProfile(SocialProvider.NAVER, member.id(), trustedEmail(member.email())));
        } catch (RestClientResponseException e) {
            // 본문은 남기지 않음
            log.warn("네이버 요청 실패: HTTP {}", e.getStatusCode().value());
            return Optional.empty();
        } catch (RestClientException e) {
            log.warn("네이버 연결 실패: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private TokenResponse requestToken(String code, String state) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("code", code);
        form.add("state", state);
        return restClient.post().uri(TOKEN_URL)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(TokenResponse.class);
    }

    private UserResponse requestUser(String accessToken) {
        return restClient.get().uri(USER_URL)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .retrieve()
                .body(UserResponse.class);
    }

    /**
     * 네이버가 만들어 준 메일 주소만. 답에 확인 여부를 알리는 칸이 없음
     * 연락처로 적어 둔 다른 메일은 지금도 본인 것인지 알 수 없음
     */
    private static String trustedEmail(String email) {
        if (email == null || !email.toLowerCase(Locale.ROOT).endsWith("@naver.com")) {
            // 주소는 남기지 않음
            log.warn("네이버 이메일을 쓸 수 없음: 이메일={}", email != null);
            return null;
        }
        return email;
    }

    /** 오류 이름과 설명. 이름만으로는 키가 틀린 것과 코드가 틀린 것을 못 가름. 숫자가 섞인 설명은 코드·키일 수 있어 버림 */
    private static String reason(TokenResponse token) {
        String error = token == null ? null : token.error();
        String description = token == null ? null : token.errorDescription();
        return (error != null && error.matches("[a-z_]{1,40}") ? error : "(코드 없음)")
                + (description != null && description.matches("[A-Za-z_ /.,]{1,100}") ? " - " + description : "");
    }

    private record TokenResponse(@JsonProperty("access_token") String accessToken, String error,
                                 @JsonProperty("error_description") String errorDescription) {
    }

    private record UserResponse(@JsonProperty("response") Member member) {
    }

    private record Member(String id, String email) {
    }
}
