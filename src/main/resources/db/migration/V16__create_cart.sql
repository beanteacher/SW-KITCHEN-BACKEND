-- 장바구니. 회원은 계정마다 하나, 비회원은 쿠키의 장바구니 ID 마다 하나다
CREATE TABLE cart (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  account_id     BIGINT      NULL,      -- 회원 장바구니. 비회원이면 NULL
  guest_key_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,   -- 비회원 쿠키의 장바구니 ID 를 SHA-256 한 값. 회원이면 NULL
  last_used_at   DATETIME(6) NOT NULL,  -- 마지막으로 쓴 시각. 비회원은 여기서 6시간이 지나면 안 보이고 지운다
  created_at     DATETIME(6) NOT NULL,
  CONSTRAINT uk_cart_account UNIQUE (account_id),
  CONSTRAINT uk_cart_guest UNIQUE (guest_key_hash),
  CONSTRAINT ck_cart_owner CHECK ((account_id IS NULL) <> (guest_key_hash IS NULL)),   -- 회원이든 비회원이든 하나만
  CONSTRAINT fk_cart_account FOREIGN KEY (account_id) REFERENCES account (id),
  INDEX ix_cart_last_used (last_used_at)   -- 비회원 정리 작업
);

-- 장바구니 한 줄. 가격은 두지 않고 볼 때마다 옵션의 지금 판매가를 읽는다
CREATE TABLE cart_item (
  cart_id            BIGINT      NOT NULL,
  product_option_id  BIGINT      NOT NULL,
  quantity           INT         NOT NULL,
  created_at         DATETIME(6) NOT NULL,   -- 담은 순서로 보여준다
  PRIMARY KEY (cart_id, product_option_id),  -- 같은 옵션은 한 줄, 다시 담으면 수량을 더한다
  CONSTRAINT ck_cart_item_qty CHECK (quantity >= 1),   -- 위 한도(신제품 99개, 재고품·중고품 보이는 수량)는 서버가 본다. 로그인 때 합친 수량은 한도를 넘어도 줄이지 않는다
  CONSTRAINT fk_cart_item_cart FOREIGN KEY (cart_id) REFERENCES cart (id),
  -- 장바구니에 담겨 있다는 이유로 제품 삭제가 막히면 안 되므로 이 줄만 옵션과 함께 지운다
  CONSTRAINT fk_cart_item_option FOREIGN KEY (product_option_id) REFERENCES product_option (id) ON DELETE CASCADE
);
