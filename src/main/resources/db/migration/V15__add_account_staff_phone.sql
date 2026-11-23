-- 직원 연락처(담당자 개인 휴대폰). 견적서·인쇄물에 담당자 이름과 함께 보인다. 비워 둘 수 있고, 고객 번호처럼 암호화한다
ALTER TABLE account
  ADD COLUMN staff_phone_enc VARCHAR(100) NULL AFTER status,
  ADD CONSTRAINT ck_account_staff_phone CHECK (staff_phone_enc IS NULL OR role <> 'CUSTOMER');
