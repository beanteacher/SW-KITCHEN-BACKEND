package com.swkitchen.order.service;

import com.swkitchen.common.payment.PaymentGateway;
import com.swkitchen.estimate.service.EstimateService;
import com.swkitchen.order.domain.OrderStatus;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderStatusHistory;
import com.swkitchen.order.repository.SalesOrderItemRepository;
import com.swkitchen.order.repository.SalesOrderRepository;
import com.swkitchen.order.repository.SalesOrderStatusHistoryRepository;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 결제 마감이 지난 주문을 끝낸다. 정리 작업이 주문마다 따로 부르므로 한 주문이 실패해도 다른 주문은 끝난다.
 * 결제 창(10분)이 지나면 시간 지남, 입금 기한이 지나면 주문 취소다. 장바구니 주문이 잡아 둔 수량은 되돌리고,
 * 견적 주문은 견적이 잡아 둔 수량이라 그대로 둔다 (견적은 견적 완료로 남아 다시 결제할 수 있다)
 */
@Service
@Transactional
@RequiredArgsConstructor
public class OrderDeadlineService {

    // 입금 기한이 지나 저절로 취소한 주문의 사유. 취소한 사람은 비워 둔다 (고객·직원 취소와 나뉜다)
    static final String UNPAID_CANCEL_REASON = "미입금 자동 취소";

    private final EstimateService estimateService;
    private final SalesOrderRepository orderRepository;
    private final SalesOrderItemRepository itemRepository;
    private final SalesOrderStatusHistoryRepository historyRepository;
    private final PaymentGateway paymentGateway;
    private final OrderStock orderStock;

    @Transactional(readOnly = true)
    public List<Long> findOverdue(LocalDateTime now) {
        return orderRepository.findByStatusInAndPayDueAtBefore(OrderStatus.AWAITING_PAYMENT, now).stream()
            .map(SalesOrder::getId)
            .toList();
    }

    /**
     * 주문을 잠그고 다시 본다. 그 사이 결제가 끝났으면 건드리지 않는다.
     * 입금 대기는 가상계좌를 먼저 닫는다. 닫지 못하면(결제 업체 오류) 주문을 그대로 두고 다음 정리 때 다시 한다
     */
    public void closeOverdue(Long orderId, LocalDateTime now) {
        SalesOrder order = orderRepository.findWithLockById(orderId).orElse(null);
        if (order == null || order.getPayDueAt() == null || !order.getPayDueAt().isBefore(now)) {
            return;
        }
        switch (order.getStatus()) {
            case PAYMENT_PENDING -> order.expire();
            case AWAITING_DEPOSIT -> {
                paymentGateway.closeVirtualAccount(order.getPortonePaymentId());
                order.cancel(null, UNPAID_CANCEL_REASON, now);
                historyRepository.save(SalesOrderStatusHistory.of(order, null, now));
            }
            default -> {
                return;
            }
        }
        orderStock.release(order);
    }

    /** 고객·직원에게 보이지 않는 오래된 결제 시도(시간 지남)를 품목과 함께 지운다 */
    public int deleteExpiredBefore(LocalDateTime before) {
        List<SalesOrder> expired = orderRepository.findByStatusAndCreatedAtBefore(OrderStatus.EXPIRED, before);
        expired.forEach(order -> itemRepository.deleteAll(order.getItems()));
        orderRepository.deleteAll(expired);
        orderRepository.flush();
        estimateService.deleteDetachedUnreferenced(expired.stream()
            .filter(SalesOrder::isEstimateOrder)
            .map(order -> order.getEstimateRequest().getId())
            .toList());
        return expired.size();
    }
}
