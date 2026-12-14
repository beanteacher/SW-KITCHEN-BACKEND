package com.swkitchen.order.repository;

import com.swkitchen.order.domain.ClaimStatus;
import com.swkitchen.order.domain.SalesOrderClaim;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOrderClaimRepository extends JpaRepository<SalesOrderClaim, Long> {

    long countByStatus(ClaimStatus status);
}
