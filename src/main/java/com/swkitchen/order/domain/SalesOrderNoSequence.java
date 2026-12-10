package com.swkitchen.order.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/**
 * 날짜마다 마지막으로 쓴 주문 순번. 주문 번호는 날짜 + 그날 순번이고(20261205-0001), 1씩 늘고 건너뛰지 않는다.
 * 번호를 매기는 트랜잭션이 실패하면 순번 증가도 함께 되돌아간다
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SalesOrderNoSequence implements Persistable<LocalDate> {

    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;

    @Id
    private LocalDate orderDate;

    // 날짜를 키로 직접 채우는 엔티티라 save() 가 늘 새 줄로 넣게 한다. 그러지 않으면 이미 있는 날의 행을 0 으로 덮어쓴다
    @Transient
    @Getter(AccessLevel.NONE)
    private boolean newEntity = true;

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

    @Override
    public LocalDate getId() {
        return orderDate;
    }

    @Override
    public boolean isNew() {
        return newEntity;
    }

    @PostLoad
    @PostPersist
    void markSaved() {
        this.newEntity = false;
    }
}
