package com.swkitchen.order.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 날짜마다 마지막으로 쓴 주문 순번. 주문 번호는 날짜 + 그날 순번이고(20261205-0001), 1씩 늘고 건너뛰지 않는다.
 * 번호를 매기는 트랜잭션이 실패하면 순번 증가도 함께 되돌아간다
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SalesOrderNoSequence {

    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;

    @Id
    private LocalDate orderDate;

    @Column(nullable = false)
    private int lastNo;

    public static SalesOrderNoSequence create(LocalDate orderDate) {
        SalesOrderNoSequence sequence = new SalesOrderNoSequence();
        sequence.orderDate = orderDate;
        return sequence;
    }

    /** 다음 순번으로 주문 번호를 만든다. 예: 20261205-0001 */
    public String issue() {
        return "%s-%04d".formatted(orderDate.format(DATE), ++lastNo);
    }
}
