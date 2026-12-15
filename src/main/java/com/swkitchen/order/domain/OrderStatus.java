package com.swkitchen.order.domain;

import java.util.EnumSet;
import java.util.Set;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 주문 상태. 고객과 직원에게 같은 이름으로 보인다 */
@Getter
@RequiredArgsConstructor
public enum OrderStatus {

    PAYMENT_PENDING(""),   // 카드 결제 창이 열려 있다. 목록에 나오지 않는다
    EXPIRED(""),           // 결제 창을 닫았거나 10분 안에 끝내지 않았다. 목록에 나오지 않는다
    AWAITING_DEPOSIT("입금 대기"),
    PAID("결제 완료"),
    READY("배송 준비 완료"),
    SHIPPING("배송 중"),
    DELIVERED("배송 완료"),
    CANCELED("주문 취소");

    /** 고객·직원에게 보이지 않는 결제 시도 상태. 주문 번호가 없다 */
    public static final Set<OrderStatus> HIDDEN = EnumSet.of(PAYMENT_PENDING, EXPIRED);

    /** 결제가 끝나지 않은 진행 중인 주문. 견적 주문이 이 상태면 견적서를 고칠 수 없다 */
    public static final Set<OrderStatus> AWAITING_PAYMENT = EnumSet.of(PAYMENT_PENDING, AWAITING_DEPOSIT);

    /** 결제가 끝나 판매된 주문 (취소 전). 인기순 판매 수량에 센다 */
    public static final Set<OrderStatus> SOLD = EnumSet.of(PAID, READY, SHIPPING, DELIVERED);

    /** 배송 완료 전 주문. 이런 주문이 있으면 탈퇴할 수 없다 */
    public static final Set<OrderStatus> BEFORE_DELIVERY = EnumSet.of(AWAITING_DEPOSIT, PAID, READY, SHIPPING);

    /** 입금을 기다리거나 결제가 끝난 주문 (취소 전). 견적은 이런 주문이 하나뿐이다 */
    public static final Set<OrderStatus> PLACED = EnumSet.of(AWAITING_DEPOSIT, PAID, READY, SHIPPING, DELIVERED);

    private final String displayName;
}
