package com.swkitchen.order.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 배송 방법. 고객이 고르지 않고 직원이 [배송 준비 완료] 때 주문마다 고른다 */
@Getter
@RequiredArgsConstructor
public enum DeliveryMethod {

    DIRECT("직접 배달"),
    PARCEL("택배");

    private final String displayName;
}
