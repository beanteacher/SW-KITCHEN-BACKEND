package com.swkitchen.order.service;

import com.swkitchen.order.domain.SalesOrderNoSequence;
import com.swkitchen.order.repository.SalesOrderNoSequenceRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 주문 번호(20261205-0001)를 매긴다. 그날 순번 행을 잠가 1씩 올리므로, 번호를 매긴 트랜잭션이 실패하면
 * 순번도 함께 되돌아가 번호가 건너뛰지 않는다
 */
@Component
@RequiredArgsConstructor
public class OrderNoIssuer {

    private final SalesOrderNoSequenceRepository sequenceRepository;
    private final DayRowCreator dayRowCreator;

    /**
     * 부르는 트랜잭션 안에서 매긴다. 그날 첫 주문이면 순번 행을 먼저 만든다.
     * 행이 있는지는 잠그지 않고 본다. 없는 행을 잠가 읽으면(FOR UPDATE) MySQL 이 그 자리에 간격 잠금을 걸어,
     * 행을 만드는 따로 된 트랜잭션이 이 잠금을 기다리다 시간 초과로 끝난다
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public String issue(LocalDate date) {
        if (!sequenceRepository.existsById(date)) {
            try {
                dayRowCreator.create(date);
            } catch (DataIntegrityViolationException conflict) {
                // 다른 주문이 먼저 만든 경우에만 그 순번을 이어 쓴다
                return sequenceRepository.findByOrderDate(date).orElseThrow(() -> conflict).issue();
            }
        }
        return sequenceRepository.findByOrderDate(date).orElseThrow().issue();
    }

    // 중복 키로 실패하면 이 트랜잭션이 끝난 뒤 호출자가 처리한다
    @Component
    @RequiredArgsConstructor
    static class DayRowCreator {

        private final SalesOrderNoSequenceRepository sequenceRepository;

        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void create(LocalDate date) {
            sequenceRepository.saveAndFlush(SalesOrderNoSequence.create(date));
        }
    }
}
