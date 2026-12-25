package com.swkitchen.order.service;

import com.swkitchen.cart.service.CartService;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.common.payment.PaymentCancelFailureLogger;
import com.swkitchen.common.payment.PaymentGateway;
import com.swkitchen.member.service.DeliveryAddressService;
import com.swkitchen.order.domain.OrderStatus;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.RefundSource;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderRefund;
import com.swkitchen.order.domain.SalesOrderStatusHistory;
import com.swkitchen.order.dto.OrderDto;
import com.swkitchen.order.repository.SalesOrderRepository;
import com.swkitchen.order.repository.SalesOrderStatusHistoryRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 결제 확인. 화면의 결제 확인과 포트원 웹훅이 같은 처리를 쓴다. 화면이 보낸 값은 믿지 않고 결제 업체에 직접 물은 금액·상태로만 판정한다.
 * 주문 행을 잠그고 상태를 보고 바꾸므로, 둘이 함께 오거나 여러 번 와도 한 번만 결제 완료되고 재고도 한 번만 빠진다.
 * 결제를 취소하고 주문을 끝낸 뒤에 오류로 답하는 경우가 있어, 오류를 던져도 그때까지 바꾼 것은 저장한다
 */
@Slf4j
@Service
@Transactional(noRollbackFor = AppException.class)
@RequiredArgsConstructor
public class PaymentConfirmService {

    private final SalesOrderRepository orderRepository;
    private final SalesOrderStatusHistoryRepository historyRepository;
    private final PaymentGateway paymentGateway;
    private final PaymentCancelFailureLogger cancelFailureLogger;
    private final OrderNoIssuer orderNoIssuer;
    private final OrderStock orderStock;
    private final CartService cartService;
    private final DeliveryAddressService addressService;
    private final OrderProperties properties;

    /** 화면의 결제 확인. 다른 고객의 주문이면 없는 주문과 같이 답한다 */
    public OrderDto.DetailResponse confirmForCustomer(Long customerId, Long orderId) {
        SalesOrder order = orderRepository.findByIdAndCustomerId(orderId, customerId)
            .orElseThrow(() -> new AppException(ErrorCode.ORDER_NOT_FOUND));

        SalesOrder confirmed = confirm(order.getPortonePaymentId());
        return OrderDto.DetailResponse.of(confirmed, LocalDate.now());
    }

    /**
     * 결제 번호로 업체에 묻고 판정한다. 업체를 부르지 못하면 주문을 바꾸지 않는다.
     * 업체 조회는 잠그기 전에 한다 (업체가 늦어도 다른 요청이 주문 행을 기다리지 않게)
     */
    public SalesOrder confirm(String paymentId) {
        PaymentGateway.Payment payment = paymentGateway.fetch(paymentId);
        SalesOrder order = orderRepository.findWithLockByPortonePaymentId(paymentId)
            .orElseThrow(() -> new AppException(ErrorCode.ORDER_NOT_FOUND));
        LocalDateTime now = LocalDateTime.now();
        settleCardRefunds(order, payment, now);

        switch (payment.status()) {
            case PAID -> onPaid(order, payment, now);
            case VIRTUAL_ACCOUNT_ISSUED -> onVirtualAccountIssued(order, payment, now);
            case NOT_PAID -> {
                if (OrderStatus.HIDDEN.contains(order.getStatus())) {
                    // 결제 창에서 취소·실패했다. 그대로 두면 결제 마감이 지나 정리된다
                    throw new AppException(ErrorCode.PAYMENT_NOT_COMPLETED);
                }
            }
        }
        return order;
    }

    /**
     * 포트원이 처리 중이라고 받았던 카드 환불을 취소 내역으로 끝낸다. 취소가 끝났다는 웹훅이 이 처리로 온다.
     * 실패로 끝났으면 환불 대기로 두고 사람이 포트원 콘솔에서 처리하도록 따로 남긴다
     */
    private void settleCardRefunds(SalesOrder order, PaymentGateway.Payment payment, LocalDateTime now) {
        for (SalesOrderRefund refund : order.getRefunds()) {
            if (!refund.isAwaitingPortOne()) {
                continue;
            }
            payment.cancellations().stream()
                .filter(cancellation -> refund.getPortoneCancellationId().equals(cancellation.id()))
                .findFirst()
                .ifPresent(cancellation -> settleCardRefund(order, refund, cancellation.status(), now));
        }
    }

    private void settleCardRefund(SalesOrder order, SalesOrderRefund refund, PaymentGateway.CancelStatus status, LocalDateTime now) {
        switch (status) {
            case SUCCEEDED -> refund.complete(RefundSource.PORTONE, null, now);
            case FAILED -> cancelFailureLogger.record(order.getPortonePaymentId(), refund.getPortoneCancellationId());
            case REQUESTED -> {
                // 아직 처리 중이다. 끝나면 포트원이 다시 알린다
            }
        }
    }

    private void onPaid(SalesOrder order, PaymentGateway.Payment payment, LocalDateTime now) {
        switch (order.getStatus()) {
            case PAYMENT_PENDING, AWAITING_DEPOSIT -> {
                if (payment.amount() != order.getTotalAmount()) {
                    autoCancel(order, payment, "결제 금액이 주문 금액과 다름");
                    endUnpaid(order, now);
                    throw new AppException(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
                }
                reflectPayment(order, payment);
                completePaid(order, now);
            }
            case EXPIRED -> {
                // 결제 창을 마감 뒤까지 열어 두었거나 정리 작업과 겹쳤다. 잡아 둔 수량은 이미 되돌렸으므로 결제를 취소한다
                autoCancel(order, payment, "결제 시간이 지남");
                throw new AppException(ErrorCode.ORDER_PAYMENT_EXPIRED);
            }
            case CANCELED -> {
                // 결제한 뒤 취소된 주문은 환불을 그때 했다. 입금 기한이 지나 취소된 주문에 입금이 들어왔으면 돌려준다
                if (order.getPaidAt() == null) {
                    autoCancel(order, payment, "입금 기한이 지남");
                    throw new AppException(ErrorCode.ORDER_PAYMENT_EXPIRED);
                }
            }
            default -> {
                // 이미 결제 완료로 처리했다 (두 번째로 온 확인·웹훅)
            }
        }
    }

    private void autoCancel(SalesOrder order, PaymentGateway.Payment payment, String reason) {
        String paymentId = order.getPortonePaymentId();
        if (payment.cancellations().stream().anyMatch(c -> c.status() != PaymentGateway.CancelStatus.FAILED)) {
            return;
        }
        PaymentGateway.Cancellation result = paymentGateway.cancel(paymentId, payment.amount(), reason);
        if (result.status() == PaymentGateway.CancelStatus.REQUESTED) {
            cancelFailureLogger.pending(paymentId, result.id());
        }
    }

    private void reflectPayment(SalesOrder order, PaymentGateway.Payment payment) {
        PaymentMethod method = switch (String.valueOf(payment.methodType())) {
            case "PaymentMethodCard", "PaymentMethodEasyPay" -> PaymentMethod.CARD;
            case "PaymentMethodVirtualAccount" -> PaymentMethod.VIRTUAL_ACCOUNT;
            default -> order.getPaymentMethod();
        };
        boolean escrow = method == PaymentMethod.VIRTUAL_ACCOUNT && payment.escrow();
        if (method != order.getPaymentMethod() || escrow != order.isEscrow()) {
            log.warn("실제 결제 반영: order={} method={} -> {} escrow={} -> {}", order.getId(),
                order.getPaymentMethod(), method, order.isEscrow(), escrow);
            order.reflectPayment(method, escrow);
        }
    }

    private void onVirtualAccountIssued(SalesOrder order, PaymentGateway.Payment payment, LocalDateTime now) {
        if (order.getStatus() != OrderStatus.PAYMENT_PENDING) {
            return;
        }
        if (payment.amount() != order.getTotalAmount()) {
            paymentGateway.closeVirtualAccount(order.getPortonePaymentId());
            endUnpaid(order, now);
            throw new AppException(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }
        if (order.isEscrow() && !payment.escrow()) {
            // 고객은 구매안전서비스를 골랐는데 업체가 일반 가상계좌를 발급했다. 고른 대로가 아니면 입금받지 않는다
            log.warn("구매안전서비스가 적용되지 않은 가상계좌라 닫았습니다: order={}", order.getId());
            paymentGateway.closeVirtualAccount(order.getPortonePaymentId());
            order.expire();
            orderStock.release(order);
            throw new AppException(ErrorCode.PAYMENT_NOT_COMPLETED);
        }
        PaymentGateway.VirtualAccount account = payment.virtualAccount();
        LocalDateTime depositDueAt = properties.depositDueAt(order.getCreatedAt().toLocalDate(), order.isEstimateOrder());
        if (!depositDueAt.equals(account.dueAt())) {
            log.warn("가상계좌 입금 기한 차이: order={} server={} portone={}", order.getId(), depositDueAt, account.dueAt());
        }
        // KCP 는 예금주를 주지 않는다. 그때는 당사 이름으로 보인다
        String holder = account.holder() == null ? properties.virtualAccountHolder() : account.holder();
        order.awaitDeposit(orderNoIssuer.issue(now.toLocalDate()), account.bankName(), account.accountNo(), holder, depositDueAt);
        historyRepository.save(SalesOrderStatusHistory.of(order, null, now));
    }

    /**
     * 결제 완료 한 트랜잭션: 주문 번호(가상계좌로 이미 있으면 그대로), 재고품·중고품을 판매로 넘기기,
     * 견적 주문은 견적을 주문 완료로, 장바구니 주문은 주문한 줄을 장바구니에서 빼기, "배송지 목록에 저장" 처리
     */
    private void completePaid(SalesOrder order, LocalDateTime now) {
        String orderNo = order.getOrderNo() == null ? orderNoIssuer.issue(now.toLocalDate()) : null;
        order.pay(orderNo, now);
        historyRepository.save(SalesOrderStatusHistory.of(order, null, now));
        orderStock.sell(order);
        if (order.isEstimateOrder()) {
            order.getEstimateRequest().markOrdered();
        } else if (order.getCustomer() != null) {
            List<Long> optionIds = order.getItems().stream().map(item -> item.getProductOption().getId()).toList();
            cartService.removeOrdered(order.getCustomer().getId(), optionIds);
        }
        if (order.getSaveAddressLabel() != null && order.getCustomer() != null) {
            addressService.saveFromOrder(order.getCustomer(), order.getSaveAddressLabel(), order.getRecipient(), order.isSaveAsDefault());
        }
    }

    /** 금액이 달라 결제를 취소했다. 보이지 않던 시도는 시간 지남, 입금 대기였으면 주문 취소로 끝내고 잡아 둔 수량을 되돌린다 */
    private void endUnpaid(SalesOrder order, LocalDateTime now) {
        log.warn("결제 금액이 주문 금액과 달라 취소했습니다: order={}", order.getId());
        if (order.getStatus() == OrderStatus.PAYMENT_PENDING) {
            order.expire();
        } else {
            order.cancel(null, null, now);
            historyRepository.save(SalesOrderStatusHistory.of(order, null, now));
        }
        orderStock.release(order);
    }
}
