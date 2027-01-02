package com.odolog.app.transfer.dto.response;

import com.odolog.app.transfer.domain.TransferPurpose;

import java.time.LocalDateTime;

/** 주인이 보는 이전 상태 */
public record TransferStatusResponse(
        /** 수락을 기다리는 요청. 없으면 null */
        Pending pending,
        TransferContents contents
) {

    public record Pending(
            String email,
            TransferPurpose purpose,
            boolean includeCustomTypes,
            boolean keepSharing,
            LocalDateTime expiresAt
    ) {
    }
}
