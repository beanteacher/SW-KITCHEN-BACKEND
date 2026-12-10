package com.swkitchen.order.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 반품·교환을 신청한 품목과 수량 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SalesOrderClaimItem {

    @EmbeddedId
    private SalesOrderClaimItemId id;

    @MapsId("claimId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "claim_id")
    private SalesOrderClaim claim;

    @MapsId("orderItemId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sales_order_item_id")
    private SalesOrderItem orderItem;

    @Column(nullable = false, updatable = false)
    private int quantity;

    public static SalesOrderClaimItem create(SalesOrderClaim claim, SalesOrderItem orderItem, int quantity) {
        SalesOrderClaimItem item = new SalesOrderClaimItem();
        item.id = new SalesOrderClaimItemId(claim.getId(), orderItem.getId());
        item.claim = claim;
        item.orderItem = orderItem;
        item.quantity = quantity;
        claim.addItem(item);
        return item;
    }

    /** 반품이면 돌려줄 금액 (주문 때 단가 × 신청 수량) */
    public long amount() {
        return (long) orderItem.getUnitPrice() * quantity;
    }
}
