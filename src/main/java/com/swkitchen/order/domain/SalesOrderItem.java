package com.swkitchen.order.domain;

import com.swkitchen.estimate.domain.EstimateItem;
import com.swkitchen.estimate.domain.ItemType;
import com.swkitchen.product.domain.Dimensions;
import com.swkitchen.product.domain.ProductOption;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 주문 품목. 주문할 때의 품명·규격·상품 코드·단가를 복사해 둔다.
 * 그 뒤 제품을 고치거나 지워도 주문 상세는 주문 때 값 그대로다
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SalesOrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sales_order_id", nullable = false, updatable = false)
    private SalesOrder order;

    // 주문서 순서. 견적 주문은 견적서 No. 그대로
    @Column(nullable = false, updatable = false)
    private int lineNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private ItemType itemType;

    // 주문제작품은 비어 있다
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_option_id", updatable = false)
    private ProductOption productOption;

    @Column(nullable = false, length = 200, updatable = false)
    private String itemName;

    @Column(nullable = false, length = 100, updatable = false)
    private String spec;

    @Column(columnDefinition = "char(13)", updatable = false)
    private String productCode;

    @Column(nullable = false, updatable = false)
    private int quantity;

    @Column(nullable = false, updatable = false)
    private int unitPrice;

    // 반품 승인된 수량. 인기순에서 뺀다
    @Column(nullable = false)
    private int returnedQty;

    /** 장바구니 주문: 지금 옵션의 판매가·품명·규격을 복사한다 */
    public static SalesOrderItem catalog(SalesOrder order, int lineNo, ProductOption option, int quantity) {
        Dimensions size = option.getDimensions();
        SalesOrderItem item = new SalesOrderItem();
        item.order = order;
        item.lineNo = lineNo;
        item.itemType = ItemType.from(option.getProduct().getSalesType());
        item.productOption = option;
        item.itemName = option.getProduct().getName();
        item.spec = "%d*%d*%d".formatted(size.widthMm(), size.depthMm(), size.heightMm());
        item.productCode = option.getProductCode();
        item.quantity = quantity;
        item.unitPrice = option.getPrice().getSalePrice();
        order.addItem(item);
        return item;
    }

    /** 견적 주문: 견적서 줄을 그대로 복사한다. 단가는 견적서 단가다 */
    public static SalesOrderItem fromEstimate(SalesOrder order, EstimateItem line) {
        SalesOrderItem item = new SalesOrderItem();
        item.order = order;
        item.lineNo = line.getLineNo();
        item.itemType = line.getItemType();
        item.productOption = line.getProductOption();
        item.itemName = line.getItemName();
        item.spec = line.getSpec();
        item.productCode = line.getProductCode();
        item.quantity = line.getQuantity();
        item.unitPrice = line.getUnitPrice();
        order.addItem(item);
        return item;
    }

    public long amount() {
        return (long) unitPrice * quantity;
    }

    public void addReturned(int quantity) {
        this.returnedQty += quantity;
    }
}
