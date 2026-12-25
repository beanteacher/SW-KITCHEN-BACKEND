package com.swkitchen.order.service;

import com.swkitchen.common.payment.PaymentGateway;
import com.swkitchen.common.payment.PaymentGatewayException;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.RefundAccount;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.repository.SalesOrderRepository;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 로컬 E2E 전용 가짜 결제사. KCP 결제 창은 사람이 눌러야 해서, E2E 를 돌릴 때만 켜서 결제를 바로 끝난 것으로 답한다.
 * 카드는 주문 금액 그대로 결제 완료, 계좌 입금은 가상계좌 발급으로 답하고, 취소·가상계좌 닫기는 늘 성공한다.
 * 계좌 입금은 deposit 으로 입금한 것으로 표시한 뒤부터 결제 완료로 답한다 (진짜는 포트원 웹훅이 알린다).
 * portone.fake-payment 가 true 일 때만 진짜 포트원 대신 쓰인다 (로컬 설정에서 E2E_FAKE_PAYMENT=true 로 켠다. 운영 설정에는 없다)
 */
@Primary
@Component
@ConditionalOnProperty(name = "portone.fake-payment", havingValue = "true")
@RequiredArgsConstructor
public class FakePaymentGateway implements PaymentGateway {

    private final SalesOrderRepository orderRepository;
    private final OrderProperties properties;

    // 입금한 것으로 표시한 계좌 입금 결제 번호. 서버를 다시 켜면 비지만, 그때는 이미 주문이 결제 완료로 바뀌어 있다
    private final Set<String> deposited = ConcurrentHashMap.newKeySet();

    @Override
    @Transactional(readOnly = true)
    public Payment fetch(String paymentId) {
        SalesOrder order = orderRepository.findByPortonePaymentId(paymentId)
            .orElseThrow(() -> new PaymentGatewayException("가짜 결제사가 모르는 결제 번호입니다: " + paymentId));
        String method = order.getPaymentMethod() == PaymentMethod.CARD ? "PaymentMethodCard" : "PaymentMethodVirtualAccount";
        if (order.getPaymentMethod() == PaymentMethod.CARD || deposited.contains(paymentId)) {
            return new Payment(Status.PAID, order.getTotalAmount(), null, List.of(), order.isEscrow(), method);
        }
        VirtualAccount account = new VirtualAccount("국민은행", "99990000" + order.getId(), null,
            properties.depositDueAt(order.getCreatedAt().toLocalDate(), order.isEstimateOrder()));
        return new Payment(Status.VIRTUAL_ACCOUNT_ISSUED, order.getTotalAmount(), account, List.of(), order.isEscrow(), method);
    }

    /** 그 주문의 가상계좌에 고객이 입금한 것으로 표시하고 결제 번호를 돌려준다. 결제 확인은 부르는 쪽이 한다 */
    @Transactional(readOnly = true)
    public String deposit(Long orderId) {
        SalesOrder order = orderRepository.findById(orderId)
            .orElseThrow(() -> new AppException(ErrorCode.ORDER_NOT_FOUND));
        deposited.add(order.getPortonePaymentId());
        return order.getPortonePaymentId();
    }

    @Override
    public Cancellation cancel(String paymentId, long amount, String reason) {
        return new Cancellation(UUID.randomUUID().toString(), CancelStatus.SUCCEEDED);
    }

    @Override
    public Cancellation cancelToAccount(String paymentId, long amount, String reason, RefundAccount refundAccount) {
        return cancel(paymentId, amount, reason);
    }

    @Override
    public void registerDelivery(String paymentId, Delivery delivery) {
        // 알릴 업체가 없다
    }

    @Override
    public void closeVirtualAccount(String paymentId) {
        // 닫을 계좌가 없다
    }
}
