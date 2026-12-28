package com.swkitchen.order.repository;

import com.swkitchen.order.domain.SalesOrderItem;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOrderItemRepository extends JpaRepository<SalesOrderItem, Long>, SalesOrderItemRepositoryCustom {

    // 주문에 쓰인 옵션은 지울 수 없다 (주문 기록이 옵션을 가리킨다)
    boolean existsByProductOptionIdIn(Collection<Long> productOptionIds);
}
