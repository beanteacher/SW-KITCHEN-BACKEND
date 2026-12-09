package com.swkitchen.order.repository;

import com.swkitchen.order.domain.OrderNoSequence;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface OrderNoSequenceRepository extends JpaRepository<OrderNoSequence, LocalDate> {

    // 같은 날 동시에 결제가 끝나도 번호가 겹치거나 건너뛰지 않게 행을 잠근다 (SELECT ... FOR UPDATE)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<OrderNoSequence> findByOrderDate(LocalDate orderDate);
}
