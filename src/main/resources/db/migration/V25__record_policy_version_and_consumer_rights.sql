-- 고객이 동의한 약관 본문의 버전(시행일). 버전을 남기기 전에 가입한 고객은 비어 있다
ALTER TABLE account_identity
  ADD COLUMN terms_version     CHAR(10) CHARACTER SET ascii COLLATE ascii_bin NULL AFTER terms_agreed_at,
  ADD COLUMN privacy_version   CHAR(10) CHARACTER SET ascii COLLATE ascii_bin NULL AFTER privacy_agreed_at,
  ADD COLUMN marketing_version CHAR(10) CHARACTER SET ascii COLLATE ascii_bin NULL AFTER marketing_changed_at;   -- 동의하거나 끌 때 화면에 있던 본문의 버전

ALTER TABLE sales_order
  ADD COLUMN escrow           BOOLEAN     NOT NULL DEFAULT FALSE AFTER payment_method,   -- 계좌 입금에서 고객이 구매안전서비스를 골랐는지
  ADD COLUMN custom_agreed_at DATETIME(6) NULL AFTER estimate_request_id,                -- 주문제작품의 단순 변심 취소·반품 제한에 동의한 시각
  ADD CONSTRAINT ck_sales_order_escrow CHECK (escrow = FALSE OR payment_method = 'VIRTUAL_ACCOUNT');

-- 반품·교환 상품이 도착한 날. 환불 기한(3영업일)을 이날부터 센다
ALTER TABLE sales_order_claim ADD COLUMN received_on DATE NULL AFTER refund_holder;

-- 구매안전서비스로 낸 돈은 결제사가 맡고 있어 직원이 이체하지 않고 포트원이 고객 계좌로 돌려준다
ALTER TABLE sales_order_refund DROP CHECK ck_sales_order_refund_method;
ALTER TABLE sales_order_refund ADD CONSTRAINT ck_sales_order_refund_method CHECK (method IN ('CARD', 'TRANSFER', 'ESCROW'));
