package com.swkitchen.common.payment;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 포트원이 처리 중이라고 받았던 카드 결제 취소가 실패로 끝난 것을 따로 모은다. logback-spring.xml 이 이 클래스의 기록을
 * logs/payment-cancel-failures.log 에 한 줄에 취소 하나씩 남기고, 직원이 이 결제 번호로 포트원 콘솔에서 다시 취소한다
 */
@Slf4j
@Component
public class PaymentCancelFailureLogger {

    public void record(String paymentId, String cancellationId) {
        log.error("paymentId={} cancellationId={} reason=포트원 취소 실패", paymentId, cancellationId);
    }
}
