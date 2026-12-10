package com.swkitchen.order.domain;

import com.swkitchen.common.security.EncryptedStringConverter;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.member.domain.Account;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Version;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 주문 한 건. 주문·결제·배송·취소를 한 행에 둔다.
 * 주문한 사람·받는 사람·품목은 주문할 때 복사해, 고객이 탈퇴하거나 제품이 바뀌어도 주문 기록은 그대로다
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SalesOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 결제 창이 열려 있거나 시간이 지난 시도에는 없다
    @Column(columnDefinition = "char(13)")
    private String orderNo;

    // 탈퇴하면 비운다
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_account_id")
    private Account customer;

    // 견적 주문만
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "estimate_request_id", updatable = false)
    private EstimateRequest estimateRequest;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    @Column(nullable = false, length = 50, updatable = false)
    private String ordererName;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "orderer_phone_enc", nullable = false, length = 100, updatable = false)
    private String ordererPhone;

    @Embedded
    private Recipient recipient;

    // "배송지 목록에 저장"을 체크했을 때만. 결제가 끝나면 이 이름으로 배송지를 저장한다
    @Column(length = 30)
    private String saveAddressLabel;

    @Column(nullable = false)
    private boolean saveAsDefault;

    @Column(nullable = false, updatable = false)
    private long totalAmount;

    // 환불 대기를 포함한 환불 합계
    @Column(nullable = false)
    private long refundedAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private PaymentMethod paymentMethod;

    @Column(nullable = false, length = 64, updatable = false)
    private String portonePaymentId;

    private LocalDateTime payDueAt;

    @Column(length = 20)
    private String vbankName;

    @Column(length = 30)
    private String vbankAccountNo;

    @Column(length = 50)
    private String vbankHolder;

    private LocalDateTime paidAt;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private DeliveryMethod deliveryMethod;

    @Column(length = 30)
    private String courier;

    @Column(length = 30)
    private String trackingNo;

    private LocalDateTime deliveredAt;

    // 직원 취소만
    @Column(length = 200)
    private String cancelReason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "canceled_by_account_id")
    private Account canceledBy;

    private LocalDateTime canceledAt;

    // 주문 일시 ([결제하기]를 누른 시각)
    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    // 화면을 연 사이 다른 직원이 먼저 바꿨으면 거부한다
    @Version
    @Column(nullable = false)
    private int version;

    // 읽기용. 저장은 SalesOrderItemRepository 로 하고, 품목을 만들 때 함께 맞춘다
    @OneToMany(mappedBy = "order")
    @OrderBy("lineNo")
    private List<SalesOrderItem> items = new ArrayList<>();

    /**
     * [결제하기]를 누르면 결제 창이 열린 상태로 만든다. 주문 번호는 결제가 끝나거나 가상계좌를 받을 때 매긴다.
     * 주문한 사람의 휴대폰 번호는 본인확인 정보에 있어 부르는 쪽이 넘긴다
     */
    public static SalesOrder create(
            Account customer,
            String ordererPhone,
            EstimateRequest estimateRequest,
            Recipient recipient,
            SaveAddress saveAddress,
            long totalAmount,
            PaymentMethod paymentMethod,
            String portonePaymentId,
            LocalDateTime payDueAt) {
        SalesOrder order = new SalesOrder();
        order.customer = customer;
        order.estimateRequest = estimateRequest;
        order.status = OrderStatus.PAYMENT_PENDING;
        order.ordererName = customer.getName();
        order.ordererPhone = ordererPhone;
        order.recipient = recipient;
        order.saveAddressLabel = saveAddress == null ? null : saveAddress.label();
        order.saveAsDefault = saveAddress != null && saveAddress.asDefault();
        order.totalAmount = totalAmount;
        order.paymentMethod = paymentMethod;
        order.portonePaymentId = portonePaymentId;
        order.payDueAt = payDueAt;
        return order;
    }

    public boolean isEstimateOrder() {
        return estimateRequest != null;
    }

    /** 가상계좌를 받았다. 고객에게 보이는 주문이 되어 번호를 매기고, 마감은 입금 기한으로 바꾼다 */
    public void awaitDeposit(String orderNo, String vbankName, String vbankAccountNo, String vbankHolder, LocalDateTime depositDueAt) {
        this.orderNo = orderNo;
        this.status = OrderStatus.AWAITING_DEPOSIT;
        this.vbankName = vbankName;
        this.vbankAccountNo = vbankAccountNo;
        this.vbankHolder = vbankHolder;
        this.payDueAt = depositDueAt;
    }

    /** 결제가 끝났다. 가상계좌로 이미 번호가 있으면 그대로 두고 새 번호는 쓰지 않는다 */
    public void pay(String newOrderNo, LocalDateTime paidAt) {
        if (orderNo == null) {
            this.orderNo = newOrderNo;
        }
        this.status = OrderStatus.PAID;
        this.paidAt = paidAt;
        this.payDueAt = null;
    }

    /** 결제 창을 닫았거나 마감 안에 결제하지 않았다. 번호를 쓰지 않는다 */
    public void expire() {
        this.status = OrderStatus.EXPIRED;
        this.payDueAt = null;
    }

    public void ready(DeliveryMethod deliveryMethod) {
        this.status = OrderStatus.READY;
        this.deliveryMethod = deliveryMethod;
    }

    /** 운송장을 넣으면 배송 중이 된다. 배송 중에 다시 넣으면 잘못 넣은 값을 고치는 것이라 상태는 그대로다 */
    public void registerTracking(String courier, String trackingNo) {
        this.courier = courier;
        this.trackingNo = trackingNo;
        this.status = OrderStatus.SHIPPING;
    }

    public void deliver(LocalDateTime deliveredAt) {
        this.status = OrderStatus.DELIVERED;
        this.deliveredAt = deliveredAt;
    }

    /** 직원 취소면 사유와 직원을 남긴다. 고객 취소·입금 기한 지남은 둘 다 비운다 */
    public void cancel(Account staff, String reason, LocalDateTime canceledAt) {
        this.status = OrderStatus.CANCELED;
        this.canceledBy = staff;
        this.cancelReason = reason;
        this.canceledAt = canceledAt;
        this.payDueAt = null;
    }

    public void addRefund(long amount) {
        this.refundedAmount += amount;
    }

    /** 탈퇴한 고객의 주문은 고객 번호만 끊고 주문 기록은 남긴다 */
    public void detachCustomer() {
        this.customer = null;
    }

    public List<SalesOrderItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    void addItem(SalesOrderItem item) {
        items.add(item);
    }

    /** 주문서의 "배송지 목록에 저장"과 "기본 배송지로" 체크 */
    public record SaveAddress(String label, boolean asDefault) {
    }
}
