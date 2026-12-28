package com.swkitchen.order.repository;

public interface SalesOrderItemRepositoryCustom {

    /** 결제 대기 중인(결제 창이 열렸거나 입금을 기다리는) 장바구니 주문이 그 옵션에 잡아 둔 수량 합 */
    int sumPendingCartQty(Long productOptionId);
}
