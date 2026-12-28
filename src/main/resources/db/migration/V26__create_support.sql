-- 1:1 문의·주문제작 문의 한 건과 직원 답변. 답변은 문의마다 하나라 같은 행에 둔다
CREATE TABLE support_inquiry (
  id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
  customer_account_id  BIGINT       NOT NULL,   -- 쓴 고객
  kind                 VARCHAR(16)  NOT NULL,   -- GENERAL 일반 / AS A/S (1:1 문의 게시판) / CUSTOM 주문제작 (주문제작 문의 게시판)
  title                VARCHAR(200) NOT NULL,
  body                 TEXT         NOT NULL,   -- 일반 텍스트로 저장한다
  answer               TEXT         NULL,       -- 직원 답변. NULL 이면 답변 대기
  staff_account_id     BIGINT       NULL,       -- 답한 담당자·관리자
  answered_at          DATETIME(6)  NULL,       -- 답변일. NULL 이면 답변 대기, 있으면 답변 완료
  created_at           DATETIME(6)  NOT NULL,   -- 등록일
  updated_at           DATETIME(6)  NOT NULL,
  CONSTRAINT ck_support_inquiry_kind CHECK (kind IN ('GENERAL','AS','CUSTOM')),
  CONSTRAINT ck_support_inquiry_content CHECK (CHAR_LENGTH(TRIM(title)) > 0 AND CHAR_LENGTH(TRIM(body)) > 0),   -- 줄바꿈·탭뿐인 글은 서버가 막는다
  CONSTRAINT ck_support_inquiry_answer CHECK (   -- 답변 세 칸은 모두 비었거나 모두 찼다
    (answer IS NULL AND staff_account_id IS NULL AND answered_at IS NULL) OR
    (answer IS NOT NULL AND CHAR_LENGTH(TRIM(answer)) > 0 AND staff_account_id IS NOT NULL AND answered_at IS NOT NULL)
  ),
  CONSTRAINT fk_support_inquiry_customer FOREIGN KEY (customer_account_id) REFERENCES account (id),
  CONSTRAINT fk_support_inquiry_staff FOREIGN KEY (staff_account_id) REFERENCES account (id),
  INDEX ix_support_inquiry_customer (customer_account_id, created_at, id),   -- 고객 내 문의 목록
  INDEX ix_support_inquiry_recent (created_at, id),                          -- 직원 목록 (거르지 않을 때)
  INDEX ix_support_inquiry_waiting (answered_at, created_at, id)             -- 답변 대기 목록(오래된 순)과 메뉴 개수
);

-- 공지 한 건 또는 FAQ 한 건
CREATE TABLE support_article (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  kind          VARCHAR(16)  NOT NULL,   -- NOTICE 공지 / FAQ
  title         VARCHAR(200) NOT NULL,   -- 공지 제목, FAQ 질문
  body          TEXT         NOT NULL,   -- 공지 본문, FAQ 답변. 일반 텍스트
  published_at  DATETIME(6)  NULL,       -- 게시일. NULL 이면 숨김
  created_at    DATETIME(6)  NOT NULL,
  updated_at    DATETIME(6)  NOT NULL,
  CONSTRAINT ck_support_article_kind CHECK (kind IN ('NOTICE','FAQ')),
  CONSTRAINT ck_support_article_content CHECK (CHAR_LENGTH(TRIM(title)) > 0 AND CHAR_LENGTH(TRIM(body)) > 0),
  INDEX ix_support_article_public (kind, published_at, id)   -- 공개 목록
);

-- 탈퇴한 고객의 분쟁 기록. 회원 정보와 나눠 3년 보관한다. 고객 계정 번호는 두지 않는다
CREATE TABLE support_dispute_record (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  customer_name     VARCHAR(50)  NOT NULL,   -- 탈퇴할 때의 이름
  phone_enc         VARCHAR(100) NOT NULL,   -- 휴대폰 번호, 암호문
  kind              VARCHAR(16)  NOT NULL,   -- support_inquiry 와 같음
  title             VARCHAR(200) NOT NULL,
  body              TEXT         NOT NULL,
  answer            TEXT         NULL,       -- 답변 전에 탈퇴했으면 NULL
  staff_account_id  BIGINT       NULL,       -- 답한 담당자·관리자
  answered_at       DATETIME(6)  NULL,
  inquired_at       DATETIME(6)  NOT NULL,   -- 문의 등록일
  expires_at        DATETIME(6)  NOT NULL,   -- 답변일(없으면 문의 등록일) + 3년
  created_at        DATETIME(6)  NOT NULL,   -- 옮긴 시각 = 탈퇴한 시각
  CONSTRAINT ck_support_dispute_record_kind CHECK (kind IN ('GENERAL','AS','CUSTOM')),
  CONSTRAINT fk_support_dispute_record_staff FOREIGN KEY (staff_account_id) REFERENCES account (id),
  INDEX ix_support_dispute_record_expires (expires_at)   -- 정리 작업
);
