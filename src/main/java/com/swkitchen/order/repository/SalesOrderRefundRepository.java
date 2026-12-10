package com.swkitchen.order.repository;

import com.swkitchen.order.domain.RefundStatus;
import com.swkitchen.order.domain.SalesOrderRefund;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface SalesOrderRefundRepository extends JpaRepository<SalesOrderRefund, Long> {

    List<SalesOrderRefund> findByOrderIdOrderByIdAsc(Long orderId);

    long countByStatus(RefundStatus status);

    // 환불 완료는 이 줄들을 id 순서로 잠근 뒤 바꾼다. 두 직원이 같은 줄을 함께 골라도 한 번만 완료된다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<SalesOrderRefund> findByIdInOrderByIdAsc(Collection<Long> ids);
}
