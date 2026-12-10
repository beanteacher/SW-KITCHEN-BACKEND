package com.swkitchen.order.repository;

import com.swkitchen.order.domain.ClaimStatus;
import com.swkitchen.order.domain.SalesOrderClaim;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOrderClaimRepository extends JpaRepository<SalesOrderClaim, Long> {

    List<SalesOrderClaim> findByOrderIdOrderByIdAsc(Long orderId);

    long countByStatus(ClaimStatus status);
}
