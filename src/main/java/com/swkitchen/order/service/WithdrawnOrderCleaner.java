package com.swkitchen.order.service;

import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.service.EstimateService;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderClaim;
import com.swkitchen.order.repository.SalesOrderClaimItemRepository;
import com.swkitchen.order.repository.SalesOrderClaimRepository;
import com.swkitchen.order.repository.SalesOrderItemRepository;
import com.swkitchen.order.repository.SalesOrderRefundRepository;
import com.swkitchen.order.repository.SalesOrderRepository;
import com.swkitchen.order.repository.SalesOrderStatusHistoryRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 탈퇴한 고객의 주문 기록은 5년 보관한 뒤 지운다. 탈퇴하지 않은 고객의 주문은 지우지 않는다.
 * FK 가 RESTRICT 라 환불 → 신청 품목 → 신청 → 상태 기록 → 품목 → 주문 → 그 주문의 견적 순서로 지운다
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WithdrawnOrderCleaner {

    static final int KEEP_YEARS = 5;

    private final SalesOrderRepository orderRepository;
    private final SalesOrderItemRepository itemRepository;
    private final SalesOrderStatusHistoryRepository historyRepository;
    private final SalesOrderClaimRepository claimRepository;
    private final SalesOrderClaimItemRepository claimItemRepository;
    private final SalesOrderRefundRepository refundRepository;
    private final EstimateService estimateService;

    @Scheduled(cron = "0 0 5 * * *", zone = "Asia/Seoul")
    @Transactional
    public void deleteExpired() {
        int deleted = deleteCreatedBefore(LocalDateTime.now().minusYears(KEEP_YEARS));
        log.info("보관 기간이 지난 탈퇴 고객의 주문 {}건을 지웠습니다", deleted);
    }

    int deleteCreatedBefore(LocalDateTime before) {
        List<SalesOrder> orders = orderRepository.findByCustomerIsNullAndCreatedAtBefore(before);
        List<Long> estimateRequestIds = orders.stream()
            .map(SalesOrder::getEstimateRequest)
            .filter(Objects::nonNull)
            .map(EstimateRequest::getId)
            .toList();
        for (SalesOrder order : orders) {
            refundRepository.deleteAll(order.getRefunds());
            order.getClaims().forEach(claim -> claimItemRepository.deleteAll(claim.getItems()));
            List<SalesOrderClaim> claims = order.getClaims();
            claimRepository.deleteAll(claims);
            historyRepository.deleteAll(historyRepository.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId()));
            itemRepository.deleteAll(order.getItems());
        }
        orderRepository.deleteAll(orders);
        orderRepository.flush();
        estimateService.deleteDetachedOrdered(estimateRequestIds);
        return orders.size();
    }
}
