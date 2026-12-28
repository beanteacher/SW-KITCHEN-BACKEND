package com.swkitchen.support.repository;

import com.swkitchen.support.domain.SupportDisputeRecord;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

// 조회는 정리 작업이 지우기 전이라도 보관 기한이 남은 것만 준다
public interface SupportDisputeRecordRepository extends JpaRepository<SupportDisputeRecord, Long> {

    Page<SupportDisputeRecord> findByExpiresAtAfterOrderByCreatedAtDescIdDesc(LocalDateTime now, Pageable pageable);

    Optional<SupportDisputeRecord> findByIdAndExpiresAtAfter(Long id, LocalDateTime now);

    int deleteByExpiresAtLessThanEqual(LocalDateTime now);
}
