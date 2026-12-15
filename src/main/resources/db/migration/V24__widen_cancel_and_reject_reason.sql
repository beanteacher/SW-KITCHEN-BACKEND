-- 직원 취소 사유·반품 거절 사유를 화면 설계대로 500자까지 받는다
-- 되돌리기: 200자를 넘는 사유가 없을 때 VARCHAR(200) 으로 되돌린다
ALTER TABLE sales_order MODIFY cancel_reason VARCHAR(500) NULL;
ALTER TABLE sales_order_claim MODIFY reject_reason VARCHAR(500) NULL;
