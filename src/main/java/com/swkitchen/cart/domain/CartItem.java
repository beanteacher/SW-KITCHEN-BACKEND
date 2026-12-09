package com.swkitchen.cart.domain;

import com.swkitchen.product.domain.ProductOption;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 장바구니 한 줄. 가격은 두지 않고 볼 때마다 옵션의 지금 판매가를 읽는다 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CartItem {

    @EmbeddedId
    private CartItemId id;

    @MapsId("cartId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cart_id")
    private Cart cart;

    @MapsId("productOptionId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_option_id")
    private ProductOption productOption;

    @Column(nullable = false)
    private int quantity;

    // 담은 순서로 보여준다. 다시 담아 수량을 더해도 처음 담은 때 그대로다
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static CartItem create(Cart cart, ProductOption option, int quantity, LocalDateTime now) {
        CartItem item = new CartItem();
        item.id = new CartItemId(cart.getId(), option.getId());
        item.cart = cart;
        item.productOption = option;
        item.quantity = quantity;
        item.createdAt = now;
        cart.addItem(item);
        return item;
    }

    /** 이미 담긴 옵션을 다시 담으면 수량을 더한다 */
    public void addQuantity(int quantity) {
        this.quantity += quantity;
    }

    public void changeQuantity(int quantity) {
        this.quantity = quantity;
    }
}
