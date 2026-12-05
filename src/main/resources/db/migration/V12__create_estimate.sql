-- 견적 요청 한 건: 고객이 쓴 요청서와 진행 상태(상태·담당자). 담당자가 맡은 뒤에는 요청서 칸을 바꾸지 않는다
CREATE TABLE estimate_request (
  id                   BIGINT AUTO_INCREMENT PRIMARY KEY,   -- 화면에 보여주지 않는다. 주소와 API 에만 쓴다
  customer_id          BIGINT       NOT NULL,
  staff_id             BIGINT       NULL,      -- 맡은 담당자·관리자. 견적 요청 상태에서는 비어 있다
  status               VARCHAR(10)  NOT NULL DEFAULT 'REQUESTED',
  business_type        VARCHAR(20)  NOT NULL,
  zip_code             CHAR(5) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  address              VARCHAR(200) NOT NULL,  -- 주소 검색 결과 (도로명)
  address_detail       VARCHAR(100) NOT NULL,
  region_sido          VARCHAR(20)  NOT NULL,  -- 목록의 지역. 주소를 잘라 쓰지 않고 주소 검색이 주는 값을 따로 둔다
  region_sigungu       VARCHAR(20)  NOT NULL,
  store_state          VARCHAR(10)  NOT NULL,
  store_area           DECIMAL(5,1) NOT NULL,  -- 고객이 짐작한 값. 현장에서 확인한 값은 견적서에 둔다
  kitchen_area         DECIMAL(5,1) NOT NULL,
  gas_type             VARCHAR(10)  NOT NULL,
  requirement          TEXT         NOT NULL,
  store_name           VARCHAR(100) NULL,
  open_date            DATE         NULL,
  main_menu            VARCHAR(200) NULL,
  power_type           VARCHAR(10)  NULL,      -- UNKNOWN(고객이 "미확인"을 고름)과 NULL(비워 둠)은 다르다
  floor                VARCHAR(3)   NOT NULL,  -- 엘리베이터 버튼 글자 그대로: B2, B1, 1, 2 …
  has_elevator         BOOLEAN      NOT NULL,
  needs_demolition     BOOLEAN      NULL,      -- 리모델링일 때만 받는다
  custom_agreed_at     DATETIME(6)  NOT NULL,  -- 주문제작품 환불 불가 동의. 요청 때 필수
  contact_time         VARCHAR(100) NULL,
  assigned_at          DATETIME(6)  NULL,
  canceled_at          DATETIME(6)  NULL,
  created_at           DATETIME(6)  NOT NULL,  -- 요청일
  updated_at           DATETIME(6)  NOT NULL,
  CONSTRAINT ck_estimate_request_status CHECK (status IN ('REQUESTED', 'ASSIGNED', 'QUOTED', 'ORDERED', 'CANCELED')),
  -- 견적 요청 상태만 담당자가 없다. 견적 요청 상태에서 취소하면 담당자가 없는 채로 취소가 된다
  CONSTRAINT ck_estimate_request_staff CHECK ((status = 'REQUESTED') = (staff_id IS NULL) OR status = 'CANCELED'),
  CONSTRAINT ck_estimate_request_business_type CHECK (business_type IN ('KOREAN', 'CHINESE', 'JAPANESE', 'WESTERN', 'SNACK', 'CAFE_BAKERY', 'CHICKEN_PUB', 'BBQ', 'BUFFET', 'CATERING')),
  CONSTRAINT ck_estimate_request_store_state CHECK (store_state IN ('NEW', 'OPERATING')),
  CONSTRAINT ck_estimate_request_gas_type CHECK (gas_type IN ('LNG', 'LPG', 'UNKNOWN')),
  CONSTRAINT ck_estimate_request_power_type CHECK (power_type IN ('SINGLE', 'THREE', 'UNKNOWN')),
  CONSTRAINT ck_estimate_request_area CHECK (store_area > 0 AND kitchen_area > 0),
  CONSTRAINT ck_estimate_request_floor CHECK (floor REGEXP '^(B[1-9]|[1-9][0-9]?)$'),   -- 지하 1~9층, 지상 1~99층
  CONSTRAINT ck_estimate_request_demolition CHECK (needs_demolition IS NULL OR store_state = 'OPERATING'),
  CONSTRAINT fk_estimate_request_customer FOREIGN KEY (customer_id) REFERENCES account (id),
  CONSTRAINT fk_estimate_request_staff FOREIGN KEY (staff_id) REFERENCES account (id),
  INDEX ix_estimate_request_status (status, created_at),            -- 견적 요청 탭·메뉴 개수
  INDEX ix_estimate_request_staff (staff_id, status, created_at),   -- 내가 맡은 견적
  INDEX ix_estimate_request_customer (customer_id, created_at)      -- 고객의 견적 문의
);

-- 요청서 첨부. 파일은 공개 주소가 없는 저장소에 두고 키만 적는다
CREATE TABLE estimate_request_file (
  id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
  estimate_request_id  BIGINT       NOT NULL,
  file_key             VARCHAR(100) NOT NULL,  -- estimates/{UUID}.{확장자}
  original_name        VARCHAR(200) NOT NULL,  -- 내려받을 때 보여줄 이름
  size_bytes           INT          NOT NULL,
  sort_order           INT          NOT NULL,
  CONSTRAINT ck_estimate_request_file_size CHECK (size_bytes BETWEEN 1 AND 20971520),   -- 20MB
  CONSTRAINT fk_estimate_request_file_request FOREIGN KEY (estimate_request_id) REFERENCES estimate_request (id)
);

-- 견적서. 견적 요청마다 하나. [견적 완료] 때 만들고, 다시 완료하면 덮어쓴다 (중간 저장이 없어 고치는 동안 고객은 예전 것을 본다)
CREATE TABLE estimate (
  id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
  estimate_request_id  BIGINT       NOT NULL,
  -- 현장에서 확인한 값. 작성 화면은 처음에 요청서 값으로 채워 보여준다
  store_area           DECIMAL(5,1) NOT NULL,
  kitchen_area         DECIMAL(5,1) NOT NULL,
  gas_type             VARCHAR(10)  NOT NULL,
  power_type           VARCHAR(10)  NULL,
  zip_code             CHAR(5) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  address              VARCHAR(200) NOT NULL,
  address_detail       VARCHAR(100) NOT NULL,
  delivery_date        DATE         NULL,      -- 납품(설치) 예정일
  staff_comment        TEXT         NULL,
  total_amount         BIGINT       NOT NULL,  -- 목록에 보이는 합계. 완료할 때마다 계산해 둔다
  quoted_at            DATETIME(6)  NOT NULL,  -- 처음 완료한 시각 = 견적일
  revised_at           DATETIME(6)  NULL,      -- 마지막으로 다시 완료한 시각 = 수정일. 담당자만 바뀌면 그대로다
  revised_by           BIGINT       NOT NULL,  -- 마지막으로 완료한 담당자·관리자
  CONSTRAINT uk_estimate_request UNIQUE (estimate_request_id),
  CONSTRAINT ck_estimate_area CHECK (store_area > 0 AND kitchen_area > 0),
  CONSTRAINT ck_estimate_gas_type CHECK (gas_type IN ('LNG', 'LPG', 'UNKNOWN')),
  CONSTRAINT ck_estimate_power_type CHECK (power_type IN ('SINGLE', 'THREE', 'UNKNOWN')),
  CONSTRAINT ck_estimate_total CHECK (total_amount >= 0),
  CONSTRAINT fk_estimate_request FOREIGN KEY (estimate_request_id) REFERENCES estimate_request (id),
  CONSTRAINT fk_estimate_revised_by FOREIGN KEY (revised_by) REFERENCES account (id)
);

-- 견적서 품목. 카탈로그 품목은 넣을 때의 제품명·규격·상품 코드·판매가를 복사해 고정한다
CREATE TABLE estimate_item (
  id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
  estimate_id        BIGINT       NOT NULL,
  line_no            INT          NOT NULL,  -- 견적서 No. 완료할 때 품명 가나다순(같으면 규격순)으로 1부터 매긴다
  item_type          VARCHAR(10)  NOT NULL,  -- NEW·STOCK·USED 는 카탈로그, CUSTOM 은 주문제작품
  product_option_id  BIGINT       NULL,
  item_name          VARCHAR(200) NOT NULL,
  spec               VARCHAR(100) NOT NULL,  -- 예: 1260*800*1900. 주문제작품은 담당자가 적은 글
  product_code       CHAR(13) CHARACTER SET ascii COLLATE ascii_bin NULL,
  quantity           INT          NOT NULL,
  unit_price         INT          NOT NULL,
  CONSTRAINT uk_estimate_item_line UNIQUE (estimate_id, line_no),
  CONSTRAINT ck_estimate_item_type CHECK (item_type IN ('NEW', 'STOCK', 'USED', 'CUSTOM')),
  CONSTRAINT ck_estimate_item_option CHECK ((item_type = 'CUSTOM') = (product_option_id IS NULL)),
  CONSTRAINT ck_estimate_item_qty CHECK (quantity >= 1),
  CONSTRAINT ck_estimate_item_price CHECK (unit_price >= 0),
  CONSTRAINT fk_estimate_item_estimate FOREIGN KEY (estimate_id) REFERENCES estimate (id),
  CONSTRAINT fk_estimate_item_option FOREIGN KEY (product_option_id) REFERENCES product_option (id),   -- 견적에 쓰인 옵션은 지울 수 없다
  INDEX ix_estimate_item_option (product_option_id)   -- 옵션을 잡아 둔 견적 찾기
);
