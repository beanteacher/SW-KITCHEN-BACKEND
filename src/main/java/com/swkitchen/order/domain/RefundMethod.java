package com.swkitchen.order.domain;

/** 돈을 돌려주는 길. 카드는 포트원 결제 취소, 계좌 입금으로 낸 돈은 직원이 고객 계좌로 이체, 구매안전서비스로 낸 돈은 포트원이 고객 계좌로 보낸다 */
public enum RefundMethod {
    CARD,
    TRANSFER,
    ESCROW
}
