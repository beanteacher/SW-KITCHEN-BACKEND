package com.swkitchen.order.repository;

import com.swkitchen.order.domain.ClaimStatus;
import com.swkitchen.order.domain.OrderClaim;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderClaimRepository extends JpaRepository<OrderClaim, Long> {

    List<OrderClaim> findByOrderIdOrderByIdAsc(Long orderId);

    long countByStatus(ClaimStatus status);
}
