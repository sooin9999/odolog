-- 이메일이 바뀌어도 그대로인 계정 번호. 앱이 기기에 남은 기록의 주인을 알아보는 데만 씀
-- 있던 계정은 무작위 값으로 채움. 숫자 id 에서 만들지 않음(가입 순서가 드러남)
ALTER TABLE users ADD COLUMN public_id varchar(12) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL AFTER id;
UPDATE users SET public_id = LEFT(SHA2(RANDOM_BYTES(32), 256), 12);
ALTER TABLE users
  MODIFY COLUMN public_id varchar(12) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  ADD UNIQUE KEY uk_users_public_id (public_id);
