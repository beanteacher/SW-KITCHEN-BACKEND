-- 고객이 저장한 배송지. 고객마다 20개까지이고, 그중 하나를 기본 배송지로 고른다
CREATE TABLE delivery_address (
  id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
  account_id           BIGINT       NOT NULL,
  label                VARCHAR(30)  NOT NULL,  -- 배송지 이름, 예: 광주점, 본사. 주문서 목록에서 고를 때 보인다
  recipient_name       VARCHAR(50)  NOT NULL,
  recipient_phone_enc  VARCHAR(100) NOT NULL,  -- 받는 사람 휴대폰 번호, 암호문
  zip_code             CHAR(5) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  address              VARCHAR(200) NOT NULL,  -- 주소 검색 결과 (도로명)
  address_detail       VARCHAR(100) NOT NULL,
  is_default           BOOLEAN      NOT NULL DEFAULT FALSE,   -- 주문서는 기본 배송지로 채워 시작한다. 한 고객에 TRUE 는 하나뿐
  -- 기본 배송지 줄에만 고객 번호, 나머지는 NULL. 아래 UNIQUE 로 고객마다 기본을 하나로 막는 데만 쓴다 (코드는 읽지 않음)
  default_owner_id     BIGINT AS (CASE WHEN is_default THEN account_id END) STORED,
  created_at           DATETIME(6)  NOT NULL,
  updated_at           DATETIME(6)  NOT NULL,
  CONSTRAINT uk_delivery_address_default UNIQUE (default_owner_id),   -- NULL 끼리는 겹쳐도 되므로 기본이 아닌 줄은 몇 개든 된다
  CONSTRAINT fk_delivery_address_account FOREIGN KEY (account_id) REFERENCES account (id),
  INDEX ix_delivery_address_account (account_id, created_at)   -- 내 배송지 목록 (저장한 순서)
);
