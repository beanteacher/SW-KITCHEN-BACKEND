-- 카드 환불도 포트원이 취소를 처리 중이면 환불 대기(PENDING)로 둔다. 끝났다는 웹훅이 오면 환불 완료한다.
-- [환불 대기] 탭은 직원이 이체할 계좌 이체 환불만 보므로 색인 앞에 method 를 둔다
-- 되돌리기: 카드 PENDING 줄이 없을 때 V19 의 제약·색인으로 되돌린다
ALTER TABLE sales_order_refund DROP CHECK ck_sales_order_refund_card;
ALTER TABLE sales_order_refund
  ADD CONSTRAINT ck_sales_order_refund_card CHECK (method = 'TRANSFER' OR portone_cancellation_id IS NOT NULL);

ALTER TABLE sales_order_refund
  DROP INDEX ix_sales_order_refund_status,
  ADD INDEX ix_sales_order_refund_status (method, status, created_at);
