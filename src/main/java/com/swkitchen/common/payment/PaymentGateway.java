package com.swkitchen.common.payment;

import java.time.LocalDateTime;

/**
 * 결제 업체(포트원). 결제 완료는 화면이 보낸 값이 아니라 여기서 업체에 직접 물은 금액·상태로만 판정한다.
 * 업체를 부르지 못하면 PaymentGatewayException 을 던지고, 부르는 쪽은 주문을 바꾸지 않는다
 */
public interface PaymentGateway {

    /** 결제 번호로 지금 결제 상태를 묻는다 */
    Payment fetch(String paymentId);

    /** 결제 전액을 취소(환불)하고 업체가 준 취소 번호를 돌려준다 */
    String cancel(String paymentId, long amount, String reason);

    /** 아직 입금하지 않은 가상계좌를 닫아 더 입금할 수 없게 한다 */
    void closeVirtualAccount(String paymentId);

    /** 업체가 본 결제 한 건 */
    record Payment(Status status, long amount, VirtualAccount virtualAccount) {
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
}
