package com.swkitchen.order.service;

import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.ItemType;
import com.swkitchen.estimate.domain.RequestSheet;
import com.swkitchen.order.domain.ClaimStatus;
import com.swkitchen.order.domain.OrderStatus;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderClaim;
import com.swkitchen.order.domain.SalesOrderItem;
import com.swkitchen.order.dto.OrderDto;
import com.swkitchen.order.repository.SalesOrderClaimRepository;
import com.swkitchen.order.repository.SalesOrderRefundRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 고객 주문 상세를 만든다. 취소·반품 신청 버튼을 정하는 규칙(cancelable·claimable·claimableQty)도 여기 한 곳에 둔다.
 * 결제 확인 응답과 고객 주문 상세가 같이 쓴다
 */
@Component
@RequiredArgsConstructor
public class OrderDetailReader {

    /** 배송 완료일로부터 이 날까지 반품·교환을 신청할 수 있다 */
    public static final int CLAIM_DAYS = 7;
    private static final Set<OrderStatus> CUSTOMER_CANCELABLE = EnumSet.of(OrderStatus.AWAITING_DEPOSIT, OrderStatus.PAID);

    private final SalesOrderClaimRepository claimRepository;
    private final SalesOrderRefundRepository refundRepository;

    public OrderDto.DetailResponse read(SalesOrder order, LocalDate today) {
        List<SalesOrderClaim> claims = claimRepository.findByOrderIdOrderByIdAsc(order.getId());
        Map<Long, Integer> requestedQty = requestedQty(claims);
        boolean claimWindowOpen = order.getStatus() == OrderStatus.DELIVERED
            && !today.isAfter(order.getDeliveredAt().toLocalDate().plusDays(CLAIM_DAYS));
        List<OrderDto.ItemResponse> items = order.getItems().stream()
            .map(item -> itemResponse(item, claimWindowOpen ? claimableQty(item, requestedQty) : 0))
            .toList();
        List<OrderDto.ClaimResponse> claimResponses = claims.stream().map(OrderDetailReader::claimResponse).toList();
        List<OrderDto.RefundResponse> refunds = refundRepository.findByOrderIdOrderByIdAsc(order.getId()).stream()
            .map(refund -> new OrderDto.RefundResponse(refund.getAmount(), refund.getStatus(), refund.getCreatedAt(), refund.getCompletedAt()))
            .toList();
        return new OrderDto.DetailResponse(
            order.getId(),
            order.getOrderNo(),
            order.getStatus(),
            order.getVersion(),
            order.getCreatedAt(),
            order.getPaidAt(),
            order.isEstimateOrder() ? OrderDto.OrderType.ESTIMATE : OrderDto.OrderType.CART,
            order.isEstimateOrder() ? order.getEstimateRequest().getId() : null,
            estimateName(order),
            order.getPaymentMethod(),
            order.getTotalAmount(),
            order.getRefundedAmount(),
            virtualAccount(order),
            order.getRecipient().getName(),
            order.getRecipient().getPhone(),
            order.getRecipient().getAddress().getZipCode(),
            order.getRecipient().getAddress().getAddress(),
            order.getRecipient().getAddress().getAddressDetail(),
            order.getRecipient().getDeliveryRequest(),
            order.getDeliveryMethod(),
            order.getCourier(),
            order.getTrackingNo(),
            order.getDeliveredAt(),
            order.getCanceledAt(),
            order.getCancelReason(),
            items,
            claimResponses,
            refunds,
            !order.isEstimateOrder() && CUSTOMER_CANCELABLE.contains(order.getStatus()),
            items.stream().anyMatch(item -> item.claimableQty() > 0));
    }

    /** 주문 내역 한 줄. 대표 이미지는 첫 카탈로그 품목의 옵션 대표 이미지 (주문제작품만 있으면 없다) */
    public OrderDto.SummaryResponse summary(SalesOrder order, LocalDate today, UnaryOperator<String> imageUrl) {
        OrderDto.DetailResponse detail = read(order, today);
        SalesOrderItem first = order.getItems().get(0);
        String image = order.getItems().stream()
            .filter(item -> item.getProductOption() != null)
            .findFirst()
            .map(item -> imageUrl.apply(item.getProductOption().getMainImageKey()))
            .orElse(null);
        return new OrderDto.SummaryResponse(
            order.getId(),
            order.getOrderNo(),
            order.getCreatedAt(),
            first.getItemName(),
            image,
            order.getItems().size(),
            order.getTotalAmount(),
            order.getStatus(),
            detail.orderType(),
            detail.estimateName(),
            order.getCourier(),
            order.getTrackingNo(),
            detail.cancelable(),
            detail.claimable());
    }

    /** 신청할 수 있는 수량 = 수량 − 반품된 수량 − 처리 중인 신청 수량. 주문제작품은 반품·교환하지 않는다 */
    private static int claimableQty(SalesOrderItem item, Map<Long, Integer> requestedQty) {
        if (item.getItemType() == ItemType.CUSTOM) {
            return 0;
        }
        return Math.max(0, item.getQuantity() - item.getReturnedQty() - requestedQty.getOrDefault(item.getId(), 0));
    }

    private static Map<Long, Integer> requestedQty(List<SalesOrderClaim> claims) {
        Map<Long, Integer> qty = new HashMap<>();
        claims.stream()
            .filter(claim -> claim.getStatus() == ClaimStatus.REQUESTED)
            .flatMap(claim -> claim.getItems().stream())
            .forEach(item -> qty.merge(item.getOrderItem().getId(), item.getQuantity(), Integer::sum));
        return qty;
    }

    private static OrderDto.ItemResponse itemResponse(SalesOrderItem item, int claimableQty) {
        return new OrderDto.ItemResponse(
            item.getId(),
            item.getLineNo(),
            item.getItemType(),
            item.getItemName(),
            item.getSpec(),
            item.getQuantity(),
            item.getUnitPrice(),
            item.amount(),
            item.getReturnedQty(),
            claimableQty);
    }

    private static OrderDto.ClaimResponse claimResponse(SalesOrderClaim claim) {
        List<OrderDto.ClaimItemResponse> items = claim.getItems().stream()
            .map(item -> new OrderDto.ClaimItemResponse(item.getOrderItem().getId(), item.getQuantity()))
            .toList();
        return new OrderDto.ClaimResponse(
            claim.getId(),
            claim.getClaimType(),
            claim.getReasonType(),
            claim.getStatus(),
            claim.getRejectReason(),
            claim.getCreatedAt(),
            items);
    }

    /** 견적 고객이 탈퇴했으면 견적에 고객이 없어 주문한 사람 이름을 쓴다 */
    private static OrderDto.EstimateName estimateName(SalesOrder order) {
        if (!order.isEstimateOrder()) {
            return null;
        }
        EstimateRequest request = order.getEstimateRequest();
        RequestSheet sheet = request.getSheet();
        String customerName = request.getCustomer() == null ? order.getOrdererName() : request.getCustomer().getName();
        return new OrderDto.EstimateName(sheet.getStoreName(), customerName, sheet.getRegionSido(), sheet.getRegionSigungu(), request.getCreatedAt());
    }

    private static OrderDto.VirtualAccount virtualAccount(SalesOrder order) {
        if (order.getPaymentMethod() != PaymentMethod.VIRTUAL_ACCOUNT || order.getVbankAccountNo() == null) {
            return null;
        }
        LocalDateTime dueAt = order.getStatus() == OrderStatus.AWAITING_DEPOSIT ? order.getPayDueAt() : null;
        return new OrderDto.VirtualAccount(order.getVbankName(), order.getVbankAccountNo(), order.getVbankHolder(), dueAt);
    }
}
