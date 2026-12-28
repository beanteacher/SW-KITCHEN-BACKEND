-- 계정(account)을 가리키는 칸은 {역할}_account_id 로 써서 어느 표에서 온 번호인지 드러낸다. 데이터는 그대로다
-- MySQL 은 CHECK 가 쓰는 칸의 이름을 바꾸지 못하므로 담당자 검사를 잠깐 빼고 다시 넣는다
ALTER TABLE estimate_request DROP CHECK ck_estimate_request_staff;

ALTER TABLE estimate_request
  RENAME COLUMN customer_id TO customer_account_id,
  RENAME COLUMN staff_id TO staff_account_id;

-- 견적 요청 상태만 담당자가 없다. 견적 요청 상태에서 취소하면 담당자가 없는 채로 취소가 된다
ALTER TABLE estimate_request
  ADD CONSTRAINT ck_estimate_request_staff CHECK ((status = 'REQUESTED') = (staff_account_id IS NULL) OR status = 'CANCELED');

ALTER TABLE estimate RENAME COLUMN revised_by TO revised_by_account_id;
