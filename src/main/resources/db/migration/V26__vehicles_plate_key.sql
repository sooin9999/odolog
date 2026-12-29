-- 번호판을 적은 띄어쓰기 그대로(plate_number) 두고, 같은 번호판인지는 공백 없는 값(plate_key)으로 가름
-- 지금까지는 공백을 지우고 저장했으므로 기존 값이 곧 비교용 값
ALTER TABLE vehicles ADD COLUMN plate_key varchar(20) NULL AFTER plate_number;
UPDATE vehicles SET plate_key = plate_number;
-- 유니크를 한 문장에서 바꿈. user_id 외래키가 쓸 인덱스가 비는 순간이 없게
ALTER TABLE vehicles
  MODIFY COLUMN plate_key varchar(20) NOT NULL,
  DROP INDEX uk_vehicles_user_plate_number,
  ADD UNIQUE KEY uk_vehicles_user_plate_number (user_id, plate_key);
