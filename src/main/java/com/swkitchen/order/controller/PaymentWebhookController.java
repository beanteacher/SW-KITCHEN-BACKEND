package com.swkitchen.order.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.common.payment.PortOneWebhookVerifier;
import com.swkitchen.order.service.PaymentWebhookService;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * 포트원 결제 웹훅 (공개 주소). 서명이 맞지 않으면 401. 결제 업체를 부르지 못하면 502 로 답해 포트원이 다시 보낸다.
 * 서명은 본문 글자 그대로 계산하므로 본문을 객체로 바꾸지 않고 받는다
 */
@RestController
@RequiredArgsConstructor
public class PaymentWebhookController {

    private final PortOneWebhookVerifier verifier;
    private final PaymentWebhookService webhookService;

    @PostMapping("/api/v1/portone/webhook")
    public ResponseEntity<ApiResponse<Void>> receive(
            @RequestHeader(name = "webhook-id", required = false) String webhookId,
            @RequestHeader(name = "webhook-timestamp", required = false) String timestamp,
            @RequestHeader(name = "webhook-signature", required = false) String signature,
            @RequestBody String body) {
        if (!verifier.verify(webhookId, timestamp, signature, body, Instant.now())) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        webhookService.handle(body);

        return ResponseEntity.ok(ApiResponse.success(null));
    }
}
