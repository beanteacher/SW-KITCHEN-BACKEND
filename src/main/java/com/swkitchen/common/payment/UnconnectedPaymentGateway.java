package com.swkitchen.common.payment;

import org.springframework.stereotype.Component;

/**
 * 포트원 결제 API 를 붙이기 전까지 쓰는 자리. 부르면 늘 업체 오류로 답해 주문은 바뀌지 않는다.
 * 포트원 결제 채널을 받으면 포트원 결제 조회·취소를 부르는 구현으로 바꾼다
 */
@Component
public class UnconnectedPaymentGateway implements PaymentGateway {

    @Override
    public Payment fetch(String paymentId) {
        throw new PaymentGatewayException("포트원 결제 연동 전입니다");
    }

    @Override
    public String cancel(String paymentId, long amount, String reason) {
        throw new PaymentGatewayException("포트원 결제 연동 전입니다");
    }

    @Override
    public void closeVirtualAccount(String paymentId) {
        throw new PaymentGatewayException("포트원 결제 연동 전입니다");
    }
}
