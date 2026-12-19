-- 환불 은행을 포트원 은행 코드(KOOKMIN, HYUNDAI_MOTOR_SECURITIES 등, 가장 긴 것 24자)로 둔다.
-- 고를 수 있는 값은 서버의 Bank enum 이 정한다
-- 되돌리기: 두 칸을 VARCHAR(10) 으로 되돌린다 (아직 10자 넘는 값이 없을 때만)
ALTER TABLE sales_order_claim MODIFY COLUMN refund_bank_code VARCHAR(30) NULL;
ALTER TABLE sales_order_refund MODIFY COLUMN refund_bank_code VARCHAR(30) NULL;
