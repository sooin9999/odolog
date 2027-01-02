package com.odolog.app.transfer.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 이전 링크의 토큰. URL 이 아니라 본문으로(주소는 로그에 남음) */
public record TransferTokenRequest(

        // 발급 토큰은 43자. 넉넉히 두되 수 MB 를 해시하지 않게
        @NotBlank
        @Size(max = 100)
        String token,

        /** 수락만 씀. 같은 번호판의 내 차에 정비 이력을 더하는 데 동의 */
        Boolean mergeIntoExisting
) {

    public boolean merges() {
        return Boolean.TRUE.equals(mergeIntoExisting);
    }
}
