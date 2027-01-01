-- 날짜로 돌아오는 일의 원래 날. 31일 마감이 2월에 28일로 줄었을 때만 31, 줄지 않았으면 NULL
-- 있던 일정은 원래 날을 알 수 없어 NULL(지금 마감일이 곧 원래 날)
-- client_key 는 다른 기록과 같은 중복 저장 방지(V22)
ALTER TABLE renewals
  ADD COLUMN intended_day int DEFAULT NULL AFTER due_date,
  ADD COLUMN client_key varchar(36) DEFAULT NULL,
  ADD UNIQUE KEY uk_renewals_client_key (client_key, vehicle_id);
