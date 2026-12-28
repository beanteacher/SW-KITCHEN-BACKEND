-- 주문 한 건: 주문·결제·배송·취소를 한 행에 둔다. 이름이 order 면 MySQL 예약어(ORDER BY)라 sales_order 로 한다
CREATE TABLE sales_order (
  id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
  order_no             CHAR(13) CHARACTER SET ascii COLLATE ascii_bin NULL,   -- 20261205-0001. 결제가 끝나거나 가상계좌를 받을 때 매긴다. 그 전(결제 창이 열림·시간 지남)은 비어 있다
  customer_account_id          BIGINT       NULL,      -- 주문한 고객. 탈퇴하면 비워 끊는다 (주문 기록은 5년 남긴다)
  estimate_request_id  BIGINT       NULL,      -- 견적 주문이면 그 견적. 장바구니 주문이면 비어 있다
  status               VARCHAR(20)  NOT NULL,
  -- 주문한 사람 (탈퇴 뒤에도 남겨야 해서 복사)
  orderer_name         VARCHAR(50)  NOT NULL,
  orderer_phone_enc    VARCHAR(100) NOT NULL,  -- 암호문
  -- 받는 사람·배송지
  recipient_name       VARCHAR(50)  NOT NULL,
  recipient_phone_enc  VARCHAR(100) NOT NULL,  -- 암호문
  zip_code             CHAR(5) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  address              VARCHAR(200) NOT NULL,
  address_detail       VARCHAR(100) NOT NULL,
  delivery_request     VARCHAR(200) NULL,      -- 배송 요청 사항
  save_address_label   VARCHAR(30)  NULL,      -- "배송지 목록에 저장"을 체크했으면 그 배송지 이름. 결제 완료 때 배송지로 저장한다
  save_as_default      BOOLEAN      NOT NULL DEFAULT FALSE,   -- "기본 배송지로"도 체크했는지
  -- 결제
  total_amount         BIGINT       NOT NULL,  -- 결제할 금액 = 품목 합계 (배송비 없음)
  refunded_amount      BIGINT       NOT NULL DEFAULT 0,   -- 환불할 금액 합계 (환불 대기 포함)
  payment_method       VARCHAR(20)  NOT NULL,
  portone_payment_id   VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,   -- 서버가 만들어 결제 창에 넘기는 결제 번호
  pay_due_at           DATETIME(6)  NULL,      -- 결제를 기다리는 마감. 카드는 결제 창을 연 뒤 10분, 계좌 입금은 입금 기한. 결제가 끝나면 비운다
  vbank_name           VARCHAR(20)  NULL,      -- 계좌 입금: 포트원이 준 가상계좌
  vbank_account_no     VARCHAR(30)  NULL,
  vbank_holder         VARCHAR(50)  NULL,
  paid_at              DATETIME(6)  NULL,      -- 결제 완료 시각. 인기순(최근 30일 판매)에 쓴다
  -- 배송
  delivery_method      VARCHAR(10)  NULL,      -- [배송 준비 완료] 때 직원이 고른다
  courier              VARCHAR(30)  NULL,
  tracking_no          VARCHAR(30)  NULL,
  delivered_at         DATETIME(6)  NULL,      -- 반품·교환 신청 7일을 여기서 센다
  -- 취소
  cancel_reason        VARCHAR(200) NULL,      -- 직원 취소 사유. 고객 취소는 비어 있다
  canceled_by_account_id          BIGINT       NULL,      -- 취소한 직원. 고객 취소·입금 기한 지남은 비어 있다
  canceled_at          DATETIME(6)  NULL,
  created_at           DATETIME(6)  NOT NULL,  -- 주문 일시 ([결제하기]를 누른 시각)
  updated_at           DATETIME(6)  NOT NULL,
  version              INT          NOT NULL DEFAULT 0,   -- 직원 두 명이 같은 주문을 동시에 바꾸지 않게 한다
  CONSTRAINT uk_sales_order_no UNIQUE (order_no),     -- 비어 있는 것끼리는 겹쳐도 된다
  CONSTRAINT ck_sales_order_no CHECK ((order_no IS NULL) = (status IN ('PAYMENT_PENDING', 'EXPIRED'))),
  CONSTRAINT uk_sales_order_payment UNIQUE (portone_payment_id),
  CONSTRAINT ck_sales_order_status CHECK (status IN ('PAYMENT_PENDING', 'EXPIRED', 'AWAITING_DEPOSIT', 'PAID', 'READY', 'SHIPPING', 'DELIVERED', 'CANCELED')),
  CONSTRAINT ck_sales_order_method CHECK (payment_method IN ('CARD', 'VIRTUAL_ACCOUNT')),
  CONSTRAINT ck_sales_order_delivery CHECK (delivery_method IN ('DIRECT', 'PARCEL')),
  CONSTRAINT ck_sales_order_amount CHECK (total_amount >= 1 AND refunded_amount BETWEEN 0 AND total_amount),
  CONSTRAINT ck_sales_order_tracking CHECK (tracking_no IS NULL OR delivery_method = 'PARCEL'),
  CONSTRAINT fk_sales_order_customer FOREIGN KEY (customer_account_id) REFERENCES account (id),
  CONSTRAINT fk_sales_order_estimate FOREIGN KEY (estimate_request_id) REFERENCES estimate_request (id),
  CONSTRAINT fk_sales_order_canceled_by FOREIGN KEY (canceled_by_account_id) REFERENCES account (id),
  INDEX ix_sales_order_customer (customer_account_id, created_at),   -- 마이페이지 주문 내역
  INDEX ix_sales_order_status (status, created_at),          -- 백오피스 탭·메뉴 개수
  INDEX ix_sales_order_due (status, pay_due_at),             -- 결제 마감이 지난 주문 찾기
  INDEX ix_sales_order_paid (paid_at)                        -- 인기순
);

-- 주문 품목. 주문할 때의 품명·규격·단가를 복사해 둔다. 그 뒤 제품을 고치거나 지워도 주문은 그대로다
CREATE TABLE sales_order_item (
  id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
  sales_order_id           BIGINT       NOT NULL,
  line_no            INT          NOT NULL,  -- 주문서 순서. 견적 주문은 견적서 No. 그대로
  item_type          VARCHAR(10)  NOT NULL,  -- NEW / STOCK / USED 는 카탈로그, CUSTOM 은 주문제작품 (견적 주문만)
  product_option_id  BIGINT       NULL,      -- 카탈로그 품목만
  item_name          VARCHAR(200) NOT NULL,
  spec               VARCHAR(100) NOT NULL,  -- 규격, 예: 1260*800*1900
  product_code       CHAR(13) CHARACTER SET ascii COLLATE ascii_bin NULL,
  quantity           INT          NOT NULL,
  unit_price         INT          NOT NULL,  -- 주문할 때의 판매가. 견적 주문은 견적서 단가
  returned_qty       INT          NOT NULL DEFAULT 0,   -- 반품 승인된 수량. 인기순에서 뺀다
  CONSTRAINT uk_sales_order_item_line UNIQUE (sales_order_id, line_no),
  CONSTRAINT ck_sales_order_item_type CHECK (item_type IN ('NEW', 'STOCK', 'USED', 'CUSTOM')),
  CONSTRAINT ck_sales_order_item_option CHECK ((item_type = 'CUSTOM') = (product_option_id IS NULL)),
  CONSTRAINT ck_sales_order_item_qty CHECK (quantity >= 1 AND returned_qty BETWEEN 0 AND quantity),
  CONSTRAINT ck_sales_order_item_price CHECK (unit_price >= 0),
  CONSTRAINT fk_sales_order_item_order FOREIGN KEY (sales_order_id) REFERENCES sales_order (id),
  CONSTRAINT fk_sales_order_item_option FOREIGN KEY (product_option_id) REFERENCES product_option (id),   -- 주문에 쓰인 옵션은 지울 수 없다
  INDEX ix_sales_order_item_option (product_option_id)
);

-- 주문 상태가 언제·누구 때문에 바뀌었는지
CREATE TABLE sales_order_status_history (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  sales_order_id    BIGINT      NOT NULL,
  status      VARCHAR(20) NOT NULL,             -- 바뀐 뒤 상태
  changed_by_account_id  BIGINT      NULL,                 -- 바꾼 직원. 고객·결제 알림·정리 작업이면 비어 있다
  created_at  DATETIME(6) NOT NULL,
  CONSTRAINT fk_sales_order_status_history_order FOREIGN KEY (sales_order_id) REFERENCES sales_order (id),
  CONSTRAINT fk_sales_order_status_history_staff FOREIGN KEY (changed_by_account_id) REFERENCES account (id),
  INDEX ix_sales_order_status_history_order (sales_order_id, created_at)
);

-- 주문 번호의 그날 순번. 1씩 늘고 건너뛰지 않는다 (AUTO_INCREMENT 는 실패한 INSERT 도 값을 써서 쓰지 않는다)
CREATE TABLE sales_order_no_sequence (
  order_date  DATE PRIMARY KEY,
  last_no     INT  NOT NULL,
  CONSTRAINT ck_sales_order_no_sequence_no CHECK (last_no BETWEEN 0 AND 9999)
);
