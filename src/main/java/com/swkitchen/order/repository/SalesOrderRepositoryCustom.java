package com.swkitchen.order.repository;

import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.dto.OrderDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface SalesOrderRepositoryCustom {

    /** 주문 관리 탭 목록. 최신 주문순 */
    Page<SalesOrder> searchAdmin(OrderDto.AdminSearchRequest request, Pageable pageable);
}
