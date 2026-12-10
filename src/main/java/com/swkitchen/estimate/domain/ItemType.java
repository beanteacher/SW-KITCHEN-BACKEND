package com.swkitchen.estimate.domain;

import com.swkitchen.product.domain.SalesType;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 견적서 품목의 구분. 카탈로그 품목은 넣을 때의 판매 구분을 그대로 적어,
 * 그 뒤 제품의 판매 구분이 바뀌어도 잡아 둔 수량과 어긋나지 않는다
 */
@Getter
@RequiredArgsConstructor
public enum ItemType {

    NEW("신제품"),
    STOCK("재고품"),
    USED("중고품"),
    CUSTOM("주문제작");

    private final String displayName;

    /** 재고를 세는 품목. 잡아 두고 판매로 넘긴다. 신제품·주문제작은 재고를 세지 않는다 */
    public boolean isStocked() {
        return this == STOCK || this == USED;
    }

    public static ItemType from(SalesType salesType) {
        return valueOf(salesType.name());
    }
}
