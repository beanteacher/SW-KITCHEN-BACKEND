package com.swkitchen.order.domain;

import com.swkitchen.member.domain.Account;
import jakarta.persistence.Column;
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
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/**
 * 돌려줄 돈 한 건 (주문 전액 취소 또는 반품 부분 환불).
 * 카드는 포트원 결제 취소로 바로 환불 완료가 되고, 계좌 입금으로 낸 돈은 환불 대기로 두었다가 직원이 이체한 뒤 환불 완료한다
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SalesOrderRefund {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sales_order_id", nullable = false, updatable = false)
    private SalesOrder order;

    // 반품 승인으로 생겼을 때만
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "claim_id", updatable = false)
    private SalesOrderClaim claim;

    @Column(nullable = false, updatable = false)
    private long amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private RefundMethod method;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private RefundStatus status;

    // 카드만
    @Column(length = 64, updatable = false)
    private String portoneCancellationId;

    // 이체할 동안만 둔다
    @Embedded
    private RefundAccount refundAccount;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private RefundSource completedSource;

    // 직원이 [환불 완료]를 눌렀을 때만
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "completed_by_account_id")
    private Account completedBy;

    private LocalDateTime completedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 포트원 결제 취소가 끝난 카드 환불. 만들 때 이미 환불 완료다 */
    public static SalesOrderRefund card(SalesOrder order, SalesOrderClaim claim, long amount, String portoneCancellationId, LocalDateTime at) {
        SalesOrderRefund refund = new SalesOrderRefund();
        refund.order = order;
        refund.claim = claim;
        refund.amount = amount;
        refund.method = RefundMethod.CARD;
        refund.portoneCancellationId = portoneCancellationId;
        refund.status = RefundStatus.DONE;
        refund.completedSource = RefundSource.PORTONE;
        refund.completedAt = at;
        order.addRefund(refund);
        return refund;
    }

    /** 직원이 이체해야 하는 환불. 이체할 계좌를 들고 환불 대기로 시작한다 */
    public static SalesOrderRefund transfer(SalesOrder order, SalesOrderClaim claim, long amount, RefundAccount account) {
        SalesOrderRefund refund = new SalesOrderRefund();
        refund.order = order;
        refund.claim = claim;
        refund.amount = amount;
        refund.method = RefundMethod.TRANSFER;
        refund.status = RefundStatus.PENDING;
        refund.refundAccount = account;
        order.addRefund(refund);
        return refund;
    }

    /**
     * 환불 완료. 직원 버튼과 나중의 은행 연동이 같은 이 처리를 부른다. 계좌는 이체가 끝났으니 지운다.
     * 이미 완료된 줄이면 아무것도 하지 않고 false (두 번 눌러도 한 번만)
     */
    public boolean complete(RefundSource source, Account staff, LocalDateTime at) {
        if (status == RefundStatus.DONE) {
            return false;
        }
        this.status = RefundStatus.DONE;
        this.completedSource = source;
        this.completedBy = staff;
        this.completedAt = at;
        this.refundAccount = null;
        return true;
    }
}
