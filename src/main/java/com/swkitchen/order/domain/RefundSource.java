package com.swkitchen.order.domain;

/**
 * 환불을 완료한 쪽. 카드는 포트원, 계좌 입금은 지금은 직원이 [환불 완료]를 누르고,
 * 나중에 은행 거래 내역을 연동하면 그 작업이 이체를 확인해 같은 처리를 부른다
 */
public enum RefundSource {
    PORTONE,
    STAFF,
    BANK_SYNC
}
