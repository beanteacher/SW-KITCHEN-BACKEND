package com.swkitchen.order.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 반품·교환 사유. 단순 변심이면 반품 배송비는 고객 부담, 불량·파손·오배송은 당사 부담이다 */
@Getter
@RequiredArgsConstructor
public enum ClaimReason {

    CHANGE_OF_MIND("단순 변심"),
    DEFECT("불량·파손"),
    WRONG_ITEM("오배송");

    private final String displayName;
}
