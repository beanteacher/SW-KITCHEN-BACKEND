package com.swkitchen.order.repository;

import com.swkitchen.order.domain.CustomerOrder;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerOrderRepository extends JpaRepository<CustomerOrder, Long> {

    Optional<CustomerOrder> findByPortonePaymentId(String portonePaymentId);
}
