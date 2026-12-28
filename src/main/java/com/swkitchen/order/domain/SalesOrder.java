package com.swkitchen.order.domain;

import com.swkitchen.common.security.EncryptedStringConverter;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.ItemType;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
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

    /** 단순 변심은 배송 완료일로부터 이 날까지 반품·교환을 신청할 수 있다 */
    public static final int CHANGE_OF_MIND_DAYS = 7;
    /** 불량·파손·오배송은 배송 완료일로부터 이 달까지 신청할 수 있다 */
    public static final int CLAIM_MONTHS = 3;
    private static final Set<OrderStatus> CUSTOMER_CANCELABLE = EnumSet.of(OrderStatus.AWAITING_DEPOSIT, OrderStatus.PAID);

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

    // 주문제작품이 든 견적 주문만
    private LocalDateTime customAgreedAt;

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
    @Column(nullable = false, length = 20)
    private PaymentMethod paymentMethod;

    // 계좌 입금에서 고객이 구매안전서비스(에스크로)를 골랐는지. 돈은 결제사가 맡고 있다
    @Column(nullable = false)
    private boolean escrow;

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
    @Column(length = 500)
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

    // 읽기용. 저장은 각 Repository 로 하고, 신청·환불을 만들 때 함께 맞춘다
    @OneToMany(mappedBy = "order")
    @OrderBy("id")
    private List<SalesOrderClaim> claims = new ArrayList<>();

    @OneToMany(mappedBy = "order")
    @OrderBy("id")
    private List<SalesOrderRefund> refunds = new ArrayList<>();

    @OneToMany(mappedBy = "order")
    @OrderBy("createdAt ASC, id ASC")
    private List<SalesOrderStatusHistory> histories = new ArrayList<>();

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

    /** 구매안전서비스로 결제한다. 계좌 입금만 고를 수 있다 */
    public void useEscrow() {
        if (paymentMethod != PaymentMethod.VIRTUAL_ACCOUNT) {
            throw new IllegalStateException("구매안전서비스는 계좌 입금만 쓴다");
        }
        this.escrow = true;
    }

    public void agreeCustom(LocalDateTime at) {
        this.customAgreedAt = at;
    }

    public boolean isEstimateOrder() {
        return estimateRequest != null;
    }

    private boolean hasCustomItem() {
        return items.stream().anyMatch(item -> item.getItemType() == ItemType.CUSTOM);
    }

    /**
     * 고객은 배송 준비 전(입금 대기·결제 완료)까지 취소한다.
     * 주문제작품이 있으면 결제한 뒤 제작을 시작할 수 있어 고객센터에서 확인하고 직원이 취소한다
     */
    public boolean isCancelableByCustomer() {
        return CUSTOMER_CANCELABLE.contains(status) && (status == OrderStatus.AWAITING_DEPOSIT || !hasCustomItem());
    }

    /** 반품·교환은 배송 완료일로부터 CLAIM_MONTHS 달까지 신청한다. 단순 변심은 더 짧다 (allowsChangeOfMind) */
    public boolean isClaimWindowOpen(LocalDate today) {
        return status == OrderStatus.DELIVERED && !today.isAfter(deliveredAt.toLocalDate().plusMonths(CLAIM_MONTHS));
    }

    public boolean isChangeOfMindOpen(LocalDate today) {
        return status == OrderStatus.DELIVERED && !today.isAfter(deliveredAt.toLocalDate().plusDays(CHANGE_OF_MIND_DAYS));
    }

    /** 단순 변심으로 신청할 수 있는 품목. 주문제작품은 불량·파손·오배송일 때만 신청한다 */
    public boolean allowsChangeOfMind(SalesOrderItem item, LocalDate today) {
        return isChangeOfMindOpen(today) && item.getItemType() != ItemType.CUSTOM;
    }

    /** 한 품목이라도 더 신청할 수 있으면 [반품·교환 신청]을 보인다 */
    public boolean isClaimable(LocalDate today) {
        return items.stream().anyMatch(item -> claimableQty(item, today) > 0);
    }

    /** 신청할 수 있는 수량 = 수량 − 반품된 수량 − 처리 중인 신청 수량. 단순 변심은 allowsChangeOfMind 도 맞아야 한다 */
    public int claimableQty(SalesOrderItem item, LocalDate today) {
        if (!isClaimWindowOpen(today)) {
            return 0;
        }
        int requested = claims.stream()
            .filter(claim -> claim.getStatus() == ClaimStatus.REQUESTED)
            .flatMap(claim -> claim.getItems().stream())
            .filter(claimItem -> claimItem.getOrderItem() == item)
            .mapToInt(SalesOrderClaimItem::getQuantity)
            .sum();
        return Math.max(0, item.getQuantity() - item.getReturnedQty() - requested);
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

    public void reflectPayment(PaymentMethod method, boolean escrow) {
        this.paymentMethod = method;
        this.escrow = escrow;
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

    /** 직원 취소면 사유와 직원을 남긴다. 고객 취소는 둘 다 비우고, 입금 기한 지남은 사유만 남긴다 */
    public void cancel(Account staff, String reason, LocalDateTime canceledAt) {
        this.status = OrderStatus.CANCELED;
        this.canceledBy = staff;
        this.cancelReason = reason;
        this.canceledAt = canceledAt;
        this.payDueAt = null;
    }

    /** [배송 준비 완료]: 결제 완료일 때만 */
    public boolean canReady() {
        return status == OrderStatus.PAID;
    }

    /** [운송장 등록]·[운송장 변경]: 택배이고 배송 준비 완료·배송 중일 때 */
    public boolean canRegisterTracking() {
        return deliveryMethod == DeliveryMethod.PARCEL && (status == OrderStatus.READY || status == OrderStatus.SHIPPING);
    }

    /** [배송 완료]: 직접 배달은 배송 준비 완료, 택배는 배송 중일 때 */
    public boolean canDeliver() {
        return deliveryMethod == DeliveryMethod.DIRECT ? status == OrderStatus.READY : status == OrderStatus.SHIPPING;
    }

    /** 계좌 입금으로 낸 돈은 고객 계좌로 돌려주므로 취소 때 환불 계좌가 필요하다 */
    public boolean needsRefundAccount() {
        return paymentMethod == PaymentMethod.VIRTUAL_ACCOUNT && paidAt != null && status != OrderStatus.CANCELED;
    }

    /** 직원 [주문 취소]: 배송 완료 전 모든 상태 */
    public boolean isCancelableByStaff() {
        return OrderStatus.BEFORE_DELIVERY.contains(status);
    }

    /** 배송 완료 전이거나 처리 중인 반품·교환 신청이 있으면 고객이 탈퇴할 수 없다 */
    public boolean blocksWithdrawal() {
        return OrderStatus.BEFORE_DELIVERY.contains(status) || claims.stream().anyMatch(claim -> claim.getStatus() == ClaimStatus.REQUESTED);
    }

    public void increaseRefundedAmount(long amount) {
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

    public List<SalesOrderClaim> getClaims() {
        return Collections.unmodifiableList(claims);
    }

    void addClaim(SalesOrderClaim claim) {
        claims.add(claim);
    }

    public List<SalesOrderRefund> getRefunds() {
        return Collections.unmodifiableList(refunds);
    }

    public List<SalesOrderStatusHistory> getHistories() {
        return Collections.unmodifiableList(histories);
    }

    void addHistory(SalesOrderStatusHistory history) {
        histories.add(history);
    }

    void addRefund(SalesOrderRefund refund) {
        refunds.add(refund);
    }

    /** 주문서의 "배송지 목록에 저장"과 "기본 배송지로" 체크 */
    public record SaveAddress(String label, boolean asDefault) {
    }
}
