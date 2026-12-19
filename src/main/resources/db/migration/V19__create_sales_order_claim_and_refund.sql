-- 반품·교환 신청. 물건이 도착하면 직원이 상태를 보고 승인하거나 사유를 적어 거절한다
CREATE TABLE sales_order_claim (
  id                     BIGINT AUTO_INCREMENT PRIMARY KEY,
  sales_order_id               BIGINT       NOT NULL,
  claim_type             VARCHAR(10)  NOT NULL,   -- 반품 / 교환
  reason_type            VARCHAR(20)  NOT NULL,   -- 단순 변심 / 불량·파손 / 오배송
  reason_detail          TEXT         NOT NULL,   -- 고객이 쓴 설명
  notice_agreed_at       DATETIME(6)  NOT NULL,   -- 반품·교환 안내를 확인했다고 체크한 시각
  -- 계좌 입금으로 낸 주문의 반품만: 직원이 이체할 계좌. 승인하면 환불 줄로 옮기고, 승인·거절하면 지운다
  refund_bank_code       VARCHAR(10)  NULL,
  refund_account_no_enc  VARCHAR(100) NULL,       -- 암호문
  refund_holder          VARCHAR(50)  NULL,
  status                 VARCHAR(10)  NOT NULL DEFAULT 'REQUESTED',
  reject_reason          VARCHAR(200) NULL,
  processed_by_account_id           BIGINT       NULL,       -- 승인·거절한 직원
  processed_at           DATETIME(6)  NULL,
  created_at             DATETIME(6)  NOT NULL,   -- 신청일
  CONSTRAINT ck_sales_order_claim_type CHECK (claim_type IN ('RETURN', 'EXCHANGE')),
  CONSTRAINT ck_sales_order_claim_reason CHECK (reason_type IN ('CHANGE_OF_MIND', 'DEFECT', 'WRONG_ITEM')),
  CONSTRAINT ck_sales_order_claim_status CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED')),
  CONSTRAINT ck_sales_order_claim_processed CHECK ((status = 'REQUESTED') = (processed_at IS NULL)),
  CONSTRAINT ck_sales_order_claim_reject CHECK ((status = 'REJECTED') = (reject_reason IS NOT NULL)),
  CONSTRAINT ck_sales_order_claim_refund CHECK (status = 'REQUESTED' OR refund_account_no_enc IS NULL),   -- 처리한 신청에는 계좌가 남지 않는다
  CONSTRAINT fk_sales_order_claim_order FOREIGN KEY (sales_order_id) REFERENCES sales_order (id),
  CONSTRAINT fk_sales_order_claim_staff FOREIGN KEY (processed_by_account_id) REFERENCES account (id),
  INDEX ix_sales_order_claim_status (status, created_at)   -- 백오피스 탭·메뉴 개수
);

-- 신청한 품목과 수량
CREATE TABLE sales_order_claim_item (
  claim_id       BIGINT NOT NULL,
  sales_order_item_id  BIGINT NOT NULL,
  quantity       INT    NOT NULL,
  PRIMARY KEY (claim_id, sales_order_item_id),
  CONSTRAINT ck_sales_order_claim_item_qty CHECK (quantity >= 1),
  CONSTRAINT fk_sales_order_claim_item_claim FOREIGN KEY (claim_id) REFERENCES sales_order_claim (id),
  CONSTRAINT fk_sales_order_claim_item_item FOREIGN KEY (sales_order_item_id) REFERENCES sales_order_item (id)
);

-- 돌려줄 돈 한 건 (주문 전액 취소 또는 반품 부분 환불).
-- 카드는 포트원 결제 취소로 바로 환불 완료, 계좌 입금은 환불 대기로 두고 직원이 이체한 뒤 환불 완료한다
CREATE TABLE sales_order_refund (
  id                       BIGINT AUTO_INCREMENT PRIMARY KEY,
  sales_order_id                 BIGINT       NOT NULL,
  claim_id                 BIGINT       NULL,     -- 반품 승인으로 생겼으면 그 신청. 주문 취소면 비어 있다
  amount                   BIGINT       NOT NULL,
  method                   VARCHAR(10)  NOT NULL, -- CARD 포트원 결제 취소 / TRANSFER 직원이 고객 계좌로 이체
  status                   VARCHAR(10)  NOT NULL, -- PENDING 환불 대기 / DONE 환불 완료
  portone_cancellation_id  VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,   -- 카드만. 포트원이 준 취소 번호
  -- 이체할 동안만 두는 계좌. 환불 완료하면 지운다
  refund_bank_code         VARCHAR(10)  NULL,
  refund_account_no_enc    VARCHAR(100) NULL,     -- 암호문
  refund_holder            VARCHAR(50)  NULL,
  completed_source         VARCHAR(10)  NULL,     -- 환불 완료한 쪽: PORTONE / STAFF / BANK_SYNC(나중의 은행 거래 내역 연동)
  completed_by_account_id             BIGINT       NULL,     -- STAFF 일 때 [환불 완료]를 누른 직원
  completed_at             DATETIME(6)  NULL,
  created_at               DATETIME(6)  NOT NULL,
  CONSTRAINT uk_sales_order_refund_portone UNIQUE (portone_cancellation_id),
  CONSTRAINT ck_sales_order_refund_amount CHECK (amount >= 1),
  CONSTRAINT ck_sales_order_refund_method CHECK (method IN ('CARD', 'TRANSFER')),
  CONSTRAINT ck_sales_order_refund_status CHECK (status IN ('PENDING', 'DONE')),
  CONSTRAINT ck_sales_order_refund_source CHECK (completed_source IN ('PORTONE', 'STAFF', 'BANK_SYNC')),
  CONSTRAINT ck_sales_order_refund_done CHECK ((status = 'DONE') = (completed_at IS NOT NULL AND completed_source IS NOT NULL)),
  CONSTRAINT ck_sales_order_refund_card CHECK (method = 'TRANSFER' OR (status = 'DONE' AND portone_cancellation_id IS NOT NULL)),
  CONSTRAINT ck_sales_order_refund_account CHECK ((method = 'TRANSFER' AND status = 'PENDING') = (refund_account_no_enc IS NOT NULL)),   -- 계좌는 이체할 동안만 남는다
  CONSTRAINT fk_sales_order_refund_order FOREIGN KEY (sales_order_id) REFERENCES sales_order (id),
  CONSTRAINT fk_sales_order_refund_claim FOREIGN KEY (claim_id) REFERENCES sales_order_claim (id),
  CONSTRAINT fk_sales_order_refund_staff FOREIGN KEY (completed_by_account_id) REFERENCES account (id),
  INDEX ix_sales_order_refund_status (status, created_at)   -- [환불 대기] 탭·개수
);
