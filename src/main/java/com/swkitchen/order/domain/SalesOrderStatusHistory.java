package com.swkitchen.order.domain;

import com.swkitchen.member.domain.Account;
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
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 주문 상태가 언제·누구 때문에 바뀌었는지. 주문 상세의 상태 기록에 보인다 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SalesOrderStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sales_order_id", nullable = false, updatable = false)
    private SalesOrder order;

    // 바뀐 뒤 상태
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private OrderStatus status;

    // 바꾼 직원. 고객·결제 알림·정리 작업이면 비어 있다
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "changed_by_account_id", updatable = false)
    private Account changedBy;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 주문의 지금 상태를 기록한다 */
    public static SalesOrderStatusHistory of(SalesOrder order, Account changedBy, LocalDateTime at) {
        SalesOrderStatusHistory history = new SalesOrderStatusHistory();
        history.order = order;
        history.status = order.getStatus();
        history.changedBy = changedBy;
        history.createdAt = at;
        order.addHistory(history);
        return history;
    }
}
