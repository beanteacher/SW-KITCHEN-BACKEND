package com.swkitchen.order.repository;

import com.swkitchen.order.domain.SalesOrderClaimItem;
import com.swkitchen.order.domain.SalesOrderClaimItemId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOrderClaimItemRepository extends JpaRepository<SalesOrderClaimItem, SalesOrderClaimItemId> {
}
