package com.swkitchen.order.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 결제를 기다리는 기간. 마감은 주문을 만들 때 계산해 주문에 적으므로, 값을 바꾸면 그 뒤 주문부터 새 기간이다.
 * 입금 기한 날 수는 주문한 날을 1일째로 센다 (7 이면 7일째 되는 날 자정, 0·1 이면 주문한 날 자정).
 * virtualAccountHolder 는 결제사가 가상계좌 예금주를 주지 않을 때 고객에게 보일 예금주(당사 이름)다
 */
@ConfigurationProperties("order")
public record OrderProperties(int cardHoldMinutes, DepositDays depositDays, String virtualAccountHolder) {

    public record DepositDays(int cart, int estimate) {
    }

    public LocalDateTime cardDueAt(LocalDateTime now) {
        return now.plus(Duration.ofMinutes(cardHoldMinutes));
    }

    public LocalDateTime depositDueAt(LocalDate orderDate, boolean estimateOrder) {
        int days = estimateOrder ? depositDays.estimate() : depositDays.cart();
        return orderDate.plusDays(Math.max(days, 1) - 1L).atTime(LocalTime.of(23, 59, 59));
    }
}
