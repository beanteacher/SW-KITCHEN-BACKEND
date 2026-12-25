package com.swkitchen.common.payment;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 처리 중인 자동 취소, 실패로 끝난 취소, 환불 뒤 저장되지 않은 주문을 기록한다.
 * logback-spring.xml 설정에 따라 logs/payment-cancel-failures.log에 한 줄에 한 건씩 남긴다.
 * 직원은 결제 번호로 포트원 콘솔에서 결과를 확인하고 필요하면 다시 취소한다.
 */
@Slf4j
@Component
public class PaymentCancelFailureLogger {

    public void pending(String paymentId, String cancellationId) {
        log.warn("paymentId={} cancellationId={} reason=처리 중이라 포트원에서 결과 확인 필요", paymentId, cancellationId);
    }

    public void refundNotCommitted(String orderNo, String paymentId, String cancellationId) {
        log.error("orderNo={} paymentId={} cancellationId={} reason=포트원 환불 후 주문 저장 미확정", orderNo, paymentId, cancellationId);
    }

    public void record(String paymentId, String cancellationId) {
        log.error("paymentId={} cancellationId={} reason=포트원 취소 실패", paymentId, cancellationId);
    }
}
