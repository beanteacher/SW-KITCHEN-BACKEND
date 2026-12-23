package com.swkitchen.order.service;

import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.common.payment.PaymentGateway;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.repository.EstimateRequestRepository;
import com.swkitchen.estimate.service.EstimateService;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.DeliveryMethod;
import com.swkitchen.order.domain.OrderStatus;
import com.swkitchen.order.domain.RefundAccount;
import com.swkitchen.order.domain.RefundMethod;
import com.swkitchen.order.domain.RefundSource;
import com.swkitchen.order.domain.RefundStatus;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderRefund;
import com.swkitchen.order.domain.SalesOrderStatusHistory;
import com.swkitchen.order.dto.OrderDto;
import com.swkitchen.order.repository.SalesOrderRefundRepository;
import com.swkitchen.order.repository.SalesOrderRepository;
import com.swkitchen.order.repository.SalesOrderStatusHistoryRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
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
    private final SalesOrderStatusHistoryRepository historyRepository;
    private final AccountRepository accountRepository;
    private final EstimateRequestRepository estimateRequestRepository;
    private final EstimateService estimateService;
    private final OrderService orderService;
    private final SalesOrderRefundRepository refundRepository;
    private final PaymentGateway paymentGateway;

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

    /** [배송 준비 완료]. 결제 완료일 때만, 견적 주문은 직접 배달만 */
    public OrderDto.AdminDetailResponse ready(Long staffId, Long id, OrderDto.ReadyRequest request) {
        SalesOrder order = lockVisible(id, request.version());
        boolean parcelEstimate = order.isEstimateOrder() && request.deliveryMethod() == DeliveryMethod.PARCEL;
        if (!order.canReady() || parcelEstimate) {
            throw new AppException(ErrorCode.ORDER_STATUS_CHANGE_NOT_ALLOWED);
        }
        order.ready(request.deliveryMethod());
        return recordChange(staffId, order);
    }

    /** [운송장 등록]은 배송 중으로 바꾸고, 배송 중에 다시 넣으면 잘못 넣은 값을 고치는 것이라 상태 기록을 남기지 않는다 */
    public OrderDto.AdminDetailResponse registerTracking(Long staffId, Long id, OrderDto.TrackingRequest request) {
        SalesOrder order = lockVisible(id, request.version());
        if (!order.canRegisterTracking()) {
            throw new AppException(ErrorCode.ORDER_STATUS_CHANGE_NOT_ALLOWED);
        }
        OrderStatus before = order.getStatus();
        order.registerTracking(request.courier(), request.trackingNo());
        if (before == OrderStatus.SHIPPING) {
            orderRepository.flush();
            return OrderDto.AdminDetailResponse.from(order);
        }
        OrderDto.AdminDetailResponse detail = recordChange(staffId, order);
        registerEscrowDelivery(order, order.getCourier(), order.getTrackingNo());
        return detail;
    }

    /**
     * [배송 완료]. 고객 반품·교환 신청 기간이 이날부터 시작한다.
     * 직접 배달은 운송장이 없어, 구매안전서비스 주문이면 이때 주문 번호로 배송을 알린다
     */
    public OrderDto.AdminDetailResponse deliver(Long staffId, Long id, OrderDto.VersionRequest request) {
        SalesOrder order = lockVisible(id, request.version());
        if (!order.canDeliver()) {
            throw new AppException(ErrorCode.ORDER_STATUS_CHANGE_NOT_ALLOWED);
        }
        order.deliver(LocalDateTime.now());
        OrderDto.AdminDetailResponse detail = recordChange(staffId, order);
        if (order.getDeliveryMethod() == DeliveryMethod.DIRECT) {
            registerEscrowDelivery(order, null, order.getOrderNo());
        }
        return detail;
    }

    // 포트원 호출은 DB 를 다 바꾼 뒤 마지막에 한다. 실패하면 트랜잭션이 되돌아가 주문은 그대로다
    private void registerEscrowDelivery(SalesOrder order, String courier, String invoiceNumber) {
        if (order.isEscrow()) {
            paymentGateway.registerDelivery(order.getPortonePaymentId(), new PaymentGateway.Delivery(courier, invoiceNumber, LocalDateTime.now()));
        }
    }

    /**
     * 직원 [주문 취소]. 배송 완료 전 모든 주문을 취소하고 낸 돈을 모두 돌려준다. 견적 주문이면 그 견적도 취소한다.
     * 다른 처리와 같은 순서로 견적 행을 먼저 잠그고 주문을 잠근다
     */
    public OrderDto.AdminDetailResponse cancel(Long staffId, Long id, OrderDto.StaffCancelRequest request) {
        SalesOrder found = findVisible(id);
        EstimateRequest estimateRequest = found.isEstimateOrder()
            ? estimateRequestRepository.findWithLockById(found.getEstimateRequest().getId()).orElseThrow()
            : null;
        SalesOrder order = lockVisible(id, request.version());
        if (!order.isCancelableByStaff()) {
            throw new AppException(ErrorCode.ORDER_NOT_CANCELABLE);
        }
        if (order.needsRefundAccount() && request.refundAccount() == null) {
            throw new AppException(ErrorCode.REFUND_ACCOUNT_REQUIRED);
        }
        if (estimateRequest != null) {
            estimateService.cancelForCanceledOrder(estimateRequest);
        }
        RefundAccount refundAccount = request.refundAccount() == null ? null : request.refundAccount().toRefundAccount();
        orderService.cancelAndRefund(order, accountRepository.getReferenceById(staffId), request.reason(), refundAccount);

        return OrderDto.AdminDetailResponse.from(order);
    }

    /** [환불 대기] 탭. 직원이 이체할 환불만 오래된 순 */
    @Transactional(readOnly = true)
    public PageResponse<OrderDto.PendingRefundResponse> searchPendingRefunds(Pageable pageable) {
        return PageResponse.from(refundRepository
            .findByMethodAndStatusOrderByCreatedAtAscIdAsc(RefundMethod.TRANSFER, RefundStatus.PENDING, pageable)
            .map(OrderDto.PendingRefundResponse::from));
    }

    @Transactional(readOnly = true)
    public OrderDto.CountResponse countPendingRefunds() {
        return new OrderDto.CountResponse(refundRepository.countByMethodAndStatus(RefundMethod.TRANSFER, RefundStatus.PENDING));
    }

    /**
     * [선택 환불 완료]. 줄을 id 순서로 잠근 뒤 이체 환불 대기만 완료한다. 두 직원이 같은 줄을 함께 골라도 한 번만 완료되고,
     * 이미 끝났거나 없거나 포트원이 끝낼 카드 환불은 건너뛴다
     */
    public OrderDto.RefundCompleteResponse completeRefunds(Long staffId, OrderDto.RefundCompleteRequest request) {
        List<Long> ids = request.refundIds().stream().distinct().toList();
        Map<Long, SalesOrderRefund> locked = refundRepository.findByIdInOrderByIdAsc(ids).stream()
            .collect(Collectors.toMap(SalesOrderRefund::getId, Function.identity()));
        Account staff = accountRepository.getReferenceById(staffId);
        LocalDateTime now = LocalDateTime.now();
        List<Long> skipped = new ArrayList<>();
        for (Long id : ids) {
            SalesOrderRefund refund = locked.get(id);
            boolean completed = refund != null && refund.getMethod() == RefundMethod.TRANSFER && refund.complete(RefundSource.STAFF, staff, now);
            if (!completed) {
                skipped.add(id);
            }
        }
        return new OrderDto.RefundCompleteResponse(ids.size() - skipped.size(), skipped);
    }

    /** 주문을 잠그고, 화면을 연 뒤 다른 사람이 바꿨으면 거부한다 */
    private SalesOrder lockVisible(Long id, int version) {
        SalesOrder order = orderRepository.findWithLockById(id)
            .filter(found -> !OrderStatus.HIDDEN.contains(found.getStatus()))
            .orElseThrow(() -> new AppException(ErrorCode.ORDER_NOT_FOUND));
        if (order.getVersion() != version) {
            throw new AppException(ErrorCode.ORDER_MODIFIED);
        }
        return order;
    }

    /** 바뀐 상태를 바꾼 직원과 함께 기록하고, 응답에 올라갈 version 을 맞춘다 */
    private OrderDto.AdminDetailResponse recordChange(Long staffId, SalesOrder order) {
        historyRepository.save(SalesOrderStatusHistory.of(order, accountRepository.getReferenceById(staffId), LocalDateTime.now()));
        orderRepository.flush();
        return OrderDto.AdminDetailResponse.from(order);
    }

    /** 결제 창이 열렸거나 시간이 지난 시도는 직원에게도 없는 주문이다 */
    private SalesOrder findVisible(Long id) {
        return orderRepository.findById(id)
            .filter(order -> !OrderStatus.HIDDEN.contains(order.getStatus()))
            .orElseThrow(() -> new AppException(ErrorCode.ORDER_NOT_FOUND));
    }
}
