package com.swkitchen.order.repository;

import com.swkitchen.order.domain.OrderStatus;
import com.swkitchen.order.domain.SalesOrder;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {

    Optional<SalesOrder> findByPortonePaymentId(String portonePaymentId);

    // 같은 고객이 결제 창을 닫고 다시 [결제하기]를 누르면 예전 장바구니 주문 시도를 찾아 정리한다
    List<SalesOrder> findByCustomerIdAndEstimateRequestIsNullAndStatus(Long customerId, OrderStatus status);
}
