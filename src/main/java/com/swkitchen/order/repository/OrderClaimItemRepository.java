package com.swkitchen.order.repository;

import com.swkitchen.order.domain.OrderClaimItem;
import com.swkitchen.order.domain.OrderClaimItemId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderClaimItemRepository extends JpaRepository<OrderClaimItem, OrderClaimItemId> {
}
