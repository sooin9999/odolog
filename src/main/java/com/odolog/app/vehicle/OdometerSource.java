package com.odolog.app.vehicle;

/** 주행거리를 적는 기록(주유·정비). vehicle 이 그 기능들을 모른 채 묻기 위한 자리 */
public interface OdometerSource {

    /** 이 차의 기록 중 limit 이하에서 가장 큰 주행거리. 없으면 null */
    Integer findHighestOdometer(Long vehicleId, int limit);
}
