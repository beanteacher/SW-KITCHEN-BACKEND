package com.swkitchen.order.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.swkitchen.common.exception.AppException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 포트원 결제 웹훅. 서명은 컨트롤러가 먼저 확인한다. 본문의 값은 믿지 않고 결제 번호만 꺼내 결제 확인과 같은 처리를 부른다
 * (화면이 닫혀도 웹훅이 결제를 마무리한다). 결제 업체를 부르지 못한 경우만 실패로 답해 포트원이 다시 보내게 한다
 */
// 트랜잭션을 걸지 않는다: DB 일은 결제 확인이 자기 트랜잭션으로 하고, 여기서 걸면 그 안의 오류가 웹훅 응답까지 되돌린다
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentWebhookService {

    private static final String TRANSACTION_PREFIX = "Transaction.";

    private final PaymentConfirmService paymentConfirmService;
    private final ObjectMapper objectMapper;

    /** 처리했거나(이미 처리한 경우·우리와 상관없는 알림 포함) 다시 받을 필요가 없으면 정상으로 끝난다 */
    public void handle(String body) {
        Event event = parse(body);
        if (event == null || event.type() == null || !event.type().startsWith(TRANSACTION_PREFIX)
                || event.data() == null || event.data().paymentId() == null) {
            // 포트원이 알림 종류를 늘려도 모르는 것은 넘긴다
            return;
        }
        try {
            paymentConfirmService.confirm(event.data().paymentId());
        } catch (AppException e) {
            // 결제 안 끝남·금액 다름·시간 지남·우리 주문 아님: 처리는 끝났고 다시 받아도 결과가 같다
            log.info("결제 웹훅 처리: {} {} → {}", event.type(), event.data().paymentId(), e.getErrorCode());
        }
    }

    private Event parse(String body) {
        try {
            return objectMapper.readValue(body, Event.class);
        } catch (JsonProcessingException e) {
            log.warn("결제 웹훅 본문을 읽지 못했습니다");
            return null;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Event(String type, Data data) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Data(String paymentId) {
    }
}
