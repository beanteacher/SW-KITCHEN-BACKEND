package com.swkitchen.order.controller;

import com.swkitchen.order.service.FakePaymentGateway;
import com.swkitchen.order.service.PaymentConfirmService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 로컬 E2E 전용: 가짜 결제사가 켜졌을 때만 있다. 계좌 입금 주문에 고객이 입금한 것처럼 만들고 결제 확인을 돌린다.
 * 진짜는 포트원 웹훅이 같은 결제 확인을 부른다. 권한은 주문 관리와 같다 (SecurityConfig 의 /api/v1/admin/order/**)
 */
@RestController
@RequestMapping("/api/v1/admin/order")
@ConditionalOnProperty(name = "portone.fake-payment", havingValue = "true")
@RequiredArgsConstructor
public class FakeDepositController {

    private final FakePaymentGateway fakePaymentGateway;
    private final PaymentConfirmService paymentConfirmService;

    @PostMapping("/{id}/fake-deposit")
    public ResponseEntity<Void> deposit(@PathVariable Long id) {
        String paymentId = fakePaymentGateway.deposit(id);
        paymentConfirmService.confirm(paymentId);

        return ResponseEntity.noContent().build();
    }
}
