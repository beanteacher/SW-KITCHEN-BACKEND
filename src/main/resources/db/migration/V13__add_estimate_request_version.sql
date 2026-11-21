-- 요청서 수정 화면을 연 사이 다른 곳(다른 기기·창)에서 먼저 고쳤으면 저장을 거부한다. 바꿀 때마다 +1
ALTER TABLE estimate_request
  ADD COLUMN version INT NOT NULL DEFAULT 0 AFTER updated_at;
