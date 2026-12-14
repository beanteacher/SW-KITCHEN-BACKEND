package com.swkitchen.order.service;

import com.swkitchen.common.config.ImageProperties;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.order.domain.OrderStatus;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.dto.OrderDto;
import com.swkitchen.order.repository.SalesOrderRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 고객의 주문 내역·상세 (마이페이지). 자기 주문만 보고, 다른 고객의 주문이나 보이지 않는 결제 시도는
 * 없는 주문과 같이 답한다
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class MyOrderService {

    private final SalesOrderRepository orderRepository;
    private final OrderDetailReader detailReader;
    private final ImageProperties imageProperties;

    // ponytail: 줄마다 신청·환불을 따로 읽는다 (한 쪽 20줄이면 40번). 느려지면 주문 id 들로 한 번에 읽는다
    public PageResponse<OrderDto.SummaryResponse> searchMine(Long customerId, Pageable pageable) {
        LocalDate today = LocalDate.now();
        return PageResponse.from(orderRepository
            .findByCustomerIdAndStatusNotInOrderByCreatedAtDescIdDesc(customerId, OrderStatus.HIDDEN, pageable)
            .map(order -> detailReader.summary(order, today, imageProperties::urlOf)));
    }

    public OrderDto.DetailResponse getMine(Long customerId, Long orderId) {
        return detailReader.read(findMine(customerId, orderId), LocalDate.now());
    }

    SalesOrder findMine(Long customerId, Long orderId) {
        return orderRepository.findByIdAndCustomerId(orderId, customerId)
            .filter(order -> !OrderStatus.HIDDEN.contains(order.getStatus()))
            .orElseThrow(() -> new AppException(ErrorCode.ORDER_NOT_FOUND));
    }
}
