package com.swkitchen.support.repository;

import com.swkitchen.support.domain.InquiryKind;
import com.swkitchen.support.domain.SupportInquiry;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface SupportInquiryRepository extends JpaRepository<SupportInquiry, Long>, SupportInquiryRepositoryCustom {

    Page<SupportInquiry> findByCustomerIdAndKindInOrderByCreatedAtDescIdDesc(Long customerId, Collection<InquiryKind> kinds, Pageable pageable);

    Optional<SupportInquiry> findByIdAndCustomerId(Long id, Long customerId);

    long countByAnsweredAtIsNull();

    // 탈퇴: 분쟁 기록인지 판단하는 동안 직원 답변이 바뀌지 않게 모두 잠근다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<SupportInquiry> findWithLockByCustomerIdOrderById(Long customerId);
}
