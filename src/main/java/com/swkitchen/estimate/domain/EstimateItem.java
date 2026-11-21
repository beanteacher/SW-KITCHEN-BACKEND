package com.swkitchen.estimate.domain;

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
 * 견적서 품목 한 줄. 카탈로그 품목은 넣을 때의 제품명·규격·상품 코드·판매가를 복사해 고정한다.
 * 제품이 나중에 바뀌어도 고객이 받은 견적서는 그대로다
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EstimateItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "estimate_id", nullable = false, updatable = false)
    private Estimate estimate;

    // 견적서 No. 완료할 때 품명 가나다순으로 다시 매긴다
    @Column(nullable = false)
    private int lineNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private ItemType itemType;

    // 주문제작품은 비어 있다
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_option_id", updatable = false)
    private ProductOption productOption;

    @Column(nullable = false, length = 200)
    private String itemName;

    @Column(nullable = false, length = 100)
    private String spec;

    @Column(columnDefinition = "char(13)", updatable = false)
    private String productCode;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false)
    private int unitPrice;

    /** 등록된 제품 옵션을 넣는다. 구분·품명·규격·상품 코드·단가는 지금 옵션 값을 복사한다 */
    public static EstimateItem catalog(Estimate estimate, int lineNo, ProductOption option, int quantity) {
        Dimensions size = option.getDimensions();
        EstimateItem item = new EstimateItem();
        item.estimate = estimate;
        item.lineNo = lineNo;
        item.itemType = ItemType.from(option.getProduct().getSalesType());
        item.productOption = option;
        item.itemName = option.getProduct().getName();
        item.spec = "%d*%d*%d".formatted(size.widthMm(), size.depthMm(), size.heightMm());
        item.productCode = option.getProductCode();
        item.quantity = quantity;
        item.unitPrice = option.getPrice().getSalePrice();
        estimate.addItem(item);
        return item;
    }

    /** 제품으로 등록하지 않은 물건을 담당자가 손으로 적어 넣는다 */
    public static EstimateItem custom(Estimate estimate, int lineNo, String itemName, String spec, int quantity, int unitPrice) {
        EstimateItem item = new EstimateItem();
        item.estimate = estimate;
        item.lineNo = lineNo;
        item.itemType = ItemType.CUSTOM;
        item.itemName = itemName;
        item.spec = spec;
        item.quantity = quantity;
        item.unitPrice = unitPrice;
        estimate.addItem(item);
        return item;
    }

    public void changeQuantity(int quantity) {
        this.quantity = quantity;
    }

    /** 주문제작품만 품명·규격·단가를 고친다. 카탈로그 품목은 넣을 때 값을 그대로 둔다 */
    public void changeCustom(String itemName, String spec, int unitPrice) {
        this.itemName = itemName;
        this.spec = spec;
        this.unitPrice = unitPrice;
    }

    public void changeLineNo(int lineNo) {
        this.lineNo = lineNo;
    }

    public long amount() {
        return (long) quantity * unitPrice;
    }
}
