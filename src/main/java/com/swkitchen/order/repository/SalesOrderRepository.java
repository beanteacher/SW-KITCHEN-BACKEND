package com.swkitchen.order.repository;

import com.swkitchen.order.domain.SalesOrder;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {

    Optional<SalesOrder> findByPortonePaymentId(String portonePaymentId);
}
