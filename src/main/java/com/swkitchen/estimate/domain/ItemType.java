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

    public static ItemType from(SalesType salesType) {
        return valueOf(salesType.name());
    }
}
