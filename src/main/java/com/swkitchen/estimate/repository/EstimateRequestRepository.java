package com.swkitchen.estimate.repository;

import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.EstimateStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface EstimateRequestRepository extends JpaRepository<EstimateRequest, Long>, EstimateRequestRepositoryCustom {

    Optional<EstimateRequest> findByIdAndCustomerId(Long id, Long customerId);

    long countByStatus(EstimateStatus status);

    // 탈퇴할 고객의 견적. 지우는 사이 직원이 맡거나 완료하지 못하게 잠근다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<EstimateRequest> findWithLockByCustomerIdAndStatusNotOrderById(Long customerId, EstimateStatus status);

    // 탈퇴: 주문 완료된 견적은 고객 번호만 끊는다
    List<EstimateRequest> findByCustomerIdAndStatus(Long customerId, EstimateStatus status);

    // 같은 견적서를 담당자와 관리자가 함께 완료해도 차례로 처리한다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<EstimateRequest> findWithLockById(Long id);

    // 고치는 사이 담당자가 맡지 못하게 행을 잠근다 (SELECT ... FOR UPDATE). 맡기가 먼저 끝났으면 맡은 상태를 읽는다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<EstimateRequest> findWithLockByIdAndCustomerId(Long id, Long customerId);
}
