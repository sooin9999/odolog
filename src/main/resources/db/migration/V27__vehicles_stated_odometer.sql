-- 직접 적은 주행거리(등록·갱신). 기록을 낮추거나 지웠을 때 차량 값이 이 아래로 내려가지 않게
-- 기존 차량은 직접 적은 값을 알 수 없음. 기록이 지금 값과 같으면 기록이 올린 것으로 보고 가장 작은 기록을, 아니면 지금 값을 씀
ALTER TABLE vehicles ADD COLUMN stated_odometer int NULL AFTER odometer;
UPDATE vehicles v
  LEFT JOIN (
    SELECT vehicle_id, MIN(km) AS lowest, MAX(km) AS highest
    FROM (
      SELECT vehicle_id, odometer AS km FROM fuel_records
      UNION ALL
      SELECT vehicle_id, service_odometer FROM maintenance_records WHERE service_odometer IS NOT NULL
    ) readings
    GROUP BY vehicle_id
  ) r ON r.vehicle_id = v.id
SET v.stated_odometer = IF(r.highest = v.odometer, r.lowest, v.odometer);
ALTER TABLE vehicles MODIFY COLUMN stated_odometer int NOT NULL;
