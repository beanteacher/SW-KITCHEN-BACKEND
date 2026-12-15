package com.swkitchen.order.repository;

import com.swkitchen.order.domain.SalesOrderItem;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOrderItemRepository extends JpaRepository<SalesOrderItem, Long>, SalesOrderItemRepositoryCustom {
}
