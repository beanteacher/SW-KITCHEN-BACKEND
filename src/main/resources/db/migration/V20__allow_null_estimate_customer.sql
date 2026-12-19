-- 주문 완료된 견적은 고객이 탈퇴해도 주문 기록으로 5년 남아야 해서, 탈퇴 때 고객 번호만 끊을 수 있게 한다
ALTER TABLE estimate_request MODIFY customer_id BIGINT NULL;
