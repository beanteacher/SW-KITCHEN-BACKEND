package com.swkitchen.common.payment;

/** 결제 업체를 부르지 못했다 (연결·시간 초과·업체 오류). 주문은 바뀌지 않고, 잠시 뒤 다시 하거나 웹훅이 처리한다 */
public class PaymentGatewayException extends RuntimeException {

    public PaymentGatewayException(String message) {
        super(message);
    }
}
