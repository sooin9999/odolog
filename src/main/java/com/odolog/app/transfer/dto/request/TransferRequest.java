package com.odolog.app.transfer.dto.request;

import com.odolog.app.common.validation.InputLimits;
import com.odolog.app.transfer.domain.TransferPurpose;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 차량 이전 요청. 주소 규칙은 가입과 동일 */
public record TransferRequest(

        @NotBlank
        @Email
        @Size(max = InputLimits.MAX_EMAIL_LENGTH)
        @Pattern(regexp = InputLimits.EMAIL_CHARS)
        String email,

        @NotNull
        TransferPurpose purpose,

        /** 중고만. 안 보내면 넘기지 않음 */
        Boolean includeCustomTypes,

        /** 가족만. 안 보내면 남지 않음 */
        Boolean keepSharing
) {

    public boolean includesCustomTypes() {
        return Boolean.TRUE.equals(includeCustomTypes);
    }

    public boolean keepsSharing() {
        return Boolean.TRUE.equals(keepSharing);
    }
}
