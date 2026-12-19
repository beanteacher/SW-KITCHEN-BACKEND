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
            dayRowCreator.create(date);
        }
        return sequenceRepository.findByOrderDate(date).orElseThrow().issue();
    }

    /**
     * 그날 순번 행을 따로 된 트랜잭션으로 만든다. 같은 날 첫 주문 둘이 함께 만들면 하나는 키가 겹쳐 실패하는데,
     * 그 실패가 결제 트랜잭션을 깨지 않게 여기서 받아 넘긴다 (이미 있으면 됐다)
     */
    @Component
    @RequiredArgsConstructor
    static class DayRowCreator {

        private final SalesOrderNoSequenceRepository sequenceRepository;

        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void create(LocalDate date) {
            try {
                sequenceRepository.saveAndFlush(SalesOrderNoSequence.create(date));
            } catch (DataIntegrityViolationException alreadyCreated) {
                // 다른 주문이 먼저 만들었다
            }
        }
    }
}
