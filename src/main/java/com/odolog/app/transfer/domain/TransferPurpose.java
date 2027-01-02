package com.odolog.app.transfer.domain;

import jakarta.persistence.AttributeConverter;

/** 차를 넘기는 목적. 무엇이 넘어가는지를 정함 */
public enum TransferPurpose {

    /** 중고로 팜. 정비의 날짜·종류·주행거리만 복사, 내 차는 지난 차량으로 */
    SALE,
    /** 가족에게 넘김. 차의 주인을 바꿔 모든 기록이 따라감 */
    FAMILY;

    /** 이름 그대로 문자열 저장. CHECK 없는 varchar 를 얻기 위한 변환기 */
    public static class Converter implements AttributeConverter<TransferPurpose, String> {

        @Override
        public String convertToDatabaseColumn(TransferPurpose value) {
            return value == null ? null : value.name();
        }

        @Override
        public TransferPurpose convertToEntityAttribute(String value) {
            return value == null ? null : TransferPurpose.valueOf(value);
        }
    }
}
