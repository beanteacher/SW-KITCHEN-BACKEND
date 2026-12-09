package com.swkitchen.order.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum RefundStatus {

    PENDING("환불 대기"),
    DONE("환불 완료");

    private final String displayName;
}
