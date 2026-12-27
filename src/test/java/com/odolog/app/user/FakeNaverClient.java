package com.odolog.app.user;

import com.odolog.app.user.domain.SocialProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Optional;

/** iOS 화면 시험용 네이버 대역. bootTestRun 에 --odolog.fake-naver=이메일 을 넘길 때만(FakeKakaoClient 와 같음) */
@Component
@Primary
@ConditionalOnProperty("odolog.fake-naver")
class FakeNaverClient extends NaverClient {

    private final String email;

    FakeNaverClient(@Value("${odolog.fake-naver}") String email) {
        super(SocialHttp.builder(), "fake", "fake", "fake");
        this.email = email;
    }

    @Override
    public URI authorizeUri(String state) {
        return URI.create("/api/auth/naver/callback?code=fake&state=" + state);
    }

    @Override
    public Optional<SocialProfile> fetchProfile(String code, String state) {
        return Optional.of(new SocialProfile(SocialProvider.NAVER, "fake-naver", email));
    }
}
