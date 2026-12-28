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
import jakarta.persistence.OneToMany;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/** 반품·교환 신청. 물건이 도착하면 직원이 상태를 보고 승인하거나 사유를 적어 거절한다 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SalesOrderClaim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sales_order_id", nullable = false, updatable = false)
    private SalesOrder order;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private ClaimType claimType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private ClaimReason reasonType;

    @Column(nullable = false, columnDefinition = "text", updatable = false)
    private String reasonDetail;

    @Column(nullable = false, updatable = false)
    private LocalDateTime noticeAgreedAt;

    // 계좌 입금으로 낸 주문의 반품만. 승인·거절하면 지운다
    @Embedded
    private RefundAccount refundAccount;

    // 반품·교환 상품이 도착한 날. 환불 기한을 이날부터 센다
    private LocalDate receivedOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ClaimStatus status;

    @Column(length = 500)
    private String rejectReason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "processed_by_account_id")
    private Account processedBy;

    private LocalDateTime processedAt;

    // 신청일
    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    // 읽기용. 저장은 SalesOrderClaimItemRepository 로 하고, 품목을 만들 때 함께 맞춘다
    @OneToMany(mappedBy = "claim")
    private List<SalesOrderClaimItem> items = new ArrayList<>();

    public static SalesOrderClaim create(
            SalesOrder order,
            ClaimType claimType,
            ClaimReason reasonType,
            String reasonDetail,
            RefundAccount refundAccount,
            LocalDateTime noticeAgreedAt) {
        SalesOrderClaim claim = new SalesOrderClaim();
        claim.order = order;
        claim.claimType = claimType;
        claim.reasonType = reasonType;
        claim.reasonDetail = reasonDetail;
        claim.refundAccount = refundAccount;
        claim.noticeAgreedAt = noticeAgreedAt;
        claim.status = ClaimStatus.REQUESTED;
        order.addClaim(claim);
        return claim;
    }

    public void receive(LocalDate receivedOn) {
        this.receivedOn = receivedOn;
    }

    /** 반품 상품을 돌려받았을 때만 있다 */
    public LocalDate refundDueOn() {
        return claimType == ClaimType.RETURN && receivedOn != null ? RefundDeadline.from(receivedOn) : null;
    }

    /** 승인하면 계좌는 환불 줄로 옮겨 가고 신청에서는 지운다. 도착일을 적지 않았으면 승인한 날로 둔다 */
    public void approve(Account staff, LocalDateTime at) {
        if (receivedOn == null) {
            this.receivedOn = at.toLocalDate();
        }
        this.status = ClaimStatus.APPROVED;
        process(staff, at);
    }

    public void reject(Account staff, String reason, LocalDateTime at) {
        this.status = ClaimStatus.REJECTED;
        this.rejectReason = reason;
        process(staff, at);
    }

    private void process(Account staff, LocalDateTime at) {
        this.processedBy = staff;
        this.processedAt = at;
        this.refundAccount = null;
    }

    public List<SalesOrderClaimItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    void addItem(SalesOrderClaimItem item) {
        items.add(item);
    }
}
