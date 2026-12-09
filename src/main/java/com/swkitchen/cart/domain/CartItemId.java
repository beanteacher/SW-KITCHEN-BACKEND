package com.swkitchen.cart.domain;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 장바구니 한 줄의 키. 같은 옵션은 한 장바구니에 한 줄뿐이다 */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class CartItemId implements Serializable {

    private Long cartId;

    private Long productOptionId;
}
