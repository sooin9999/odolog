package com.odolog.app.transfer.dto.response;

/** 차에 쌓인 기록 수. 보내기 전과 수락하기 전에 무엇이 넘어가는지 보여 주는 용도 */
public record TransferContents(
        /** 만든 종류의 기록도 포함 */
        long maintenanceRecords,
        /** 그중 내가 만든 종류의 기록. 중고는 함께 넘길지 고름 */
        long customTypeRecords,
        long fuelRecords,
        long expenses,
        long renewals
) {
}
