package com.swkitchen.order.repository;

import com.swkitchen.order.domain.RefundMethod;
import com.swkitchen.order.domain.RefundStatus;
import com.swkitchen.order.domain.SalesOrderRefund;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface SalesOrderRefundRepository extends JpaRepository<SalesOrderRefund, Long> {

    // [환불 대기] 탭은 직원이 이체할 환불만 보인다 (카드 환불 처리 중은 포트원이 끝낸다)
    long countByMethodAndStatus(RefundMethod method, RefundStatus status);

    Page<SalesOrderRefund> findByMethodAndStatusOrderByCreatedAtAscIdAsc(RefundMethod method, RefundStatus status, Pageable pageable);

    // 환불 완료는 이 줄들을 id 순서로 잠근 뒤 바꾼다. 두 직원이 같은 줄을 함께 골라도 한 번만 완료된다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<SalesOrderRefund> findByIdInOrderByIdAsc(Collection<Long> ids);
}
