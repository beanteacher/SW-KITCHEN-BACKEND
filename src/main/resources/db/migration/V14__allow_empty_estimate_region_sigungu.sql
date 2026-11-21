-- 세종특별자치시는 아래에 시·군·구가 없어 주소 검색이 시·군·구를 비워 준다
ALTER TABLE estimate_request
  MODIFY COLUMN region_sigungu VARCHAR(20) NULL;
