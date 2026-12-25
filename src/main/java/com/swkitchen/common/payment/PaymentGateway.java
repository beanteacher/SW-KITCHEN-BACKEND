package com.swkitchen.common.payment;

import com.swkitchen.order.domain.RefundAccount;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 결제 업체(포트원). 결제 완료는 화면이 보낸 값이 아니라 여기서 업체에 직접 물은 금액·상태로만 판정한다.
 * 업체를 부르지 못하면 PaymentGatewayException 을 던지고, 부르는 쪽은 주문을 바꾸지 않는다
 */
public interface PaymentGateway {

    /** 결제 번호로 지금 결제 상태를 묻는다 */
    Payment fetch(String paymentId);

    /** 결제를 취소(환불)한다. 업체가 취소를 받지 못했으면(실패) PaymentGatewayException */
    Cancellation cancel(String paymentId, long amount, String reason);

    /** 구매안전서비스로 낸 결제를 취소하고 고객 계좌로 돌려준다. 업체가 취소를 받지 못했으면(실패) PaymentGatewayException */
    Cancellation cancelToAccount(String paymentId, long amount, String reason, RefundAccount refundAccount);

    /** 구매안전서비스 결제의 배송을 업체에 알린다. 알려야 고객이 구매를 확정하고 업체가 대금을 넘긴다 */
    void registerDelivery(String paymentId, Delivery delivery);

    /** 아직 입금하지 않은 가상계좌를 닫아 더 입금할 수 없게 한다 */
    void closeVirtualAccount(String paymentId);

    /** 업체가 본 결제 한 건. cancellations 는 이 결제에 걸린 취소 내역, escrow 는 구매안전서비스로 결제했는지 */
    record Payment(Status status, long amount, VirtualAccount virtualAccount, List<Cancellation> cancellations, boolean escrow, String methodType) {
        public Payment(Status status, long amount, VirtualAccount virtualAccount, List<Cancellation> cancellations, boolean escrow) {
            this(status, amount, virtualAccount, cancellations, escrow, null);
        }

        public Payment(Status status, long amount, VirtualAccount virtualAccount, List<Cancellation> cancellations) {
            this(status, amount, virtualAccount, cancellations, false);
        }
    }

    /** 보낸 배송. 직접 배달은 courier 가 없고 invoiceNumber 에 주문 번호를 쓴다 */
    record Delivery(String courier, String invoiceNumber, LocalDateTime sentAt) {
    }

    /** 취소 한 건. REQUESTED 는 업체가 취소를 받아 처리 중이다 */
    record Cancellation(String id, CancelStatus status) {
    }

    /** 가상계좌 발급일 때만 */
    record VirtualAccount(String bankName, String accountNo, String holder, LocalDateTime dueAt) {
    }

    enum Status {
        PAID,
        VIRTUAL_ACCOUNT_ISSUED,
        // 결제 전·실패·취소 등 결제가 끝나지 않음
        NOT_PAID
    }

    enum CancelStatus {
        SUCCEEDED,
        REQUESTED,
        FAILED
    }
}
