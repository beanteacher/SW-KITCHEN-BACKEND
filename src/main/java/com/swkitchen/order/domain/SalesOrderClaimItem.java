package com.swkitchen.order.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/** 반품·교환을 신청한 품목과 수량 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SalesOrderClaimItem implements Persistable<SalesOrderClaimItemId> {

    @EmbeddedId
    private SalesOrderClaimItemId id;

    // 키를 직접 채우는 엔티티라 save() 가 새 줄로 알아보게 한다. 없으면 먼저 읽어 보고 복사본을 저장한다
    @Transient
    @Getter(AccessLevel.NONE)
    private boolean newEntity = true;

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

    @Override
    public boolean isNew() {
        return newEntity;
    }

    @PostLoad
    @PostPersist
    void markSaved() {
        this.newEntity = false;
    }
}
