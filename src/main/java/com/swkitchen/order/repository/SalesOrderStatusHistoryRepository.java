package com.swkitchen.order.repository;

import com.swkitchen.order.domain.SalesOrderStatusHistory;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOrderStatusHistoryRepository extends JpaRepository<SalesOrderStatusHistory, Long> {

    List<SalesOrderStatusHistory> findByOrderIdOrderByCreatedAtAscIdAsc(Long orderId);
}
