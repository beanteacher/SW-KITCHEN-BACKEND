package com.swkitchen.order.repository;

import com.swkitchen.order.domain.ClaimStatus;
import com.swkitchen.order.domain.SalesOrderClaim;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface SalesOrderClaimRepository extends JpaRepository<SalesOrderClaim, Long> {

    long countByStatus(ClaimStatus status);

    // 신청 탭: 먼저 온 신청부터 처리한다
    Page<SalesOrderClaim> findByStatusOrderByCreatedAtAscIdAsc(ClaimStatus status, Pageable pageable);

    // 승인·거절 탭: 최근 처리순
    Page<SalesOrderClaim> findByStatusOrderByProcessedAtDescIdDesc(ClaimStatus status, Pageable pageable);

    // 승인·거절은 신청을 잠근 뒤 판단한다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<SalesOrderClaim> findWithLockById(Long id);
}
