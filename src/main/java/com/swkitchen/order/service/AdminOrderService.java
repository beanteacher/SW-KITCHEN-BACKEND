package com.swkitchen.order.service;

import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.order.domain.OrderStatus;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.dto.OrderDto;
import com.swkitchen.order.repository.SalesOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 백오피스 주문 관리. 담당자·관리자가 같은 목록을 보고 처리한다 (주문에 담당자를 두지 않는다) */
@Service
@Transactional
@RequiredArgsConstructor
public class AdminOrderService {

    private final SalesOrderRepository orderRepository;

    @Transactional(readOnly = true)
    public PageResponse<OrderDto.AdminSummaryResponse> search(OrderDto.AdminSearchRequest request, Pageable pageable) {
        return PageResponse.from(orderRepository.searchAdmin(request, pageable).map(OrderDto.AdminSummaryResponse::from));
    }

    @Transactional(readOnly = true)
    public OrderDto.CountResponse countPaid() {
        return new OrderDto.CountResponse(orderRepository.countByStatus(OrderStatus.PAID));
    }

    @Transactional(readOnly = true)
    public OrderDto.AdminDetailResponse get(Long id) {
        return OrderDto.AdminDetailResponse.from(findVisible(id));
    }

    /** 결제 창이 열렸거나 시간이 지난 시도는 직원에게도 없는 주문이다 */
    private SalesOrder findVisible(Long id) {
        return orderRepository.findById(id)
            .filter(order -> !OrderStatus.HIDDEN.contains(order.getStatus()))
            .orElseThrow(() -> new AppException(ErrorCode.ORDER_NOT_FOUND));
    }
}
