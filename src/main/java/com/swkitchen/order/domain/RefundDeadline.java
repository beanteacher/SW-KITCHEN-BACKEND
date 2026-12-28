package com.swkitchen.order.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** 환불 기한: 취소한 날 또는 반품 상품을 돌려받은 날부터 3영업일 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RefundDeadline {

    private static final int BUSINESS_DAYS = 3;

    // ponytail: 공휴일은 영업일로 센다. 기한이 법정 기한보다 늦어지지는 않고 앞당겨질 뿐이다. 공휴일까지 빼려면 휴일 달력을 더한다
    public static LocalDate from(LocalDate start) {
        LocalDate date = start;
        int counted = 0;
        while (counted < BUSINESS_DAYS) {
            date = date.plusDays(1);
            if (date.getDayOfWeek() != DayOfWeek.SATURDAY && date.getDayOfWeek() != DayOfWeek.SUNDAY) {
                counted++;
            }
        }
        return date;
    }
}
