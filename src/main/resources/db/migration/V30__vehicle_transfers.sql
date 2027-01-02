-- 지난 차량. 중고로 판 차를 지우지 않고 보기만 가능하게 남김. null 이면 지금 타는 차
ALTER TABLE vehicles ADD COLUMN archived_at datetime(6) NULL AFTER photo_id;

-- 차량 이전 요청. 차 한 대에 하나(다시 보내면 앞의 것을 지움). 수락·취소하면 행을 지움
CREATE TABLE vehicle_transfers (
  id bigint(20) NOT NULL AUTO_INCREMENT,
  created_at datetime(6) NOT NULL,
  updated_at datetime(6) NOT NULL,
  vehicle_id bigint(20) NOT NULL,
  email varchar(100) NOT NULL,
  purpose varchar(10) NOT NULL,
  include_custom_types bit(1) NOT NULL,
  keep_sharing bit(1) NOT NULL,
  token_hash varchar(64) NOT NULL,
  expires_at datetime(6) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_vehicle_transfers_vehicle (vehicle_id),
  UNIQUE KEY uk_vehicle_transfers_token_hash (token_hash),
  CONSTRAINT fk_vehicle_transfers_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicles (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
