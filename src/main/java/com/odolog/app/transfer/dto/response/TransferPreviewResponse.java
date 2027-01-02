package com.odolog.app.transfer.dto.response;

import com.odolog.app.transfer.domain.TransferPurpose;

/** 수락 화면의 안내. 어느 차를 누가 왜 넘기고 무엇을 받는지 */
public record TransferPreviewResponse(
        TransferPurpose purpose,
        String manufacturer,
        String modelName,
        String plateNumber,
        String ownerNickname,
        /** 내가 보낸 요청의 링크를 연 경우. 수락하면 400 */
        boolean mine,
        /** 내 차에 같은 번호판이 있음. 중고는 그 차에 더할지 묻고, 가족은 수락할 수 없음 */
        boolean plateTaken,
        /** 가족 기록의 통화. 내 통화와 다르면 합계에서 빠진다고 알림. 중고는 금액이 없어 null */
        String currency,
        /** 실제로 받는 수. 중고는 정비만 */
        TransferContents contents
) {
}
