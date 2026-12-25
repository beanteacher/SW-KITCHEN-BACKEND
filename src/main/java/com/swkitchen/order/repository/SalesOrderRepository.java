package com.swkitchen.order.repository;

import com.swkitchen.order.domain.OrderStatus;
import com.swkitchen.order.domain.SalesOrder;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long>, SalesOrderRepositoryCustom {

    Optional<SalesOrder> findByPortonePaymentId(String portonePaymentId);

    // 결제 확인은 결제 번호로 주문을 잠근 뒤 판정한다. 화면의 확인과 웹훅이 함께 와도 한쪽이 끝날 때까지 기다린다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<SalesOrder> findWithLockByPortonePaymentId(String portonePaymentId);

    Optional<SalesOrder> findByIdAndCustomerId(Long id, Long customerId);

    boolean existsByEstimateRequestId(Long estimateRequestId);

    Optional<SalesOrder> findFirstByEstimateRequestIdOrderByIdDesc(Long estimateRequestId);

    // 직원에게 보이는 주문(결제 창·시간이 지난 시도 빼고)이 된 견적인지
    boolean existsByEstimateRequestIdAndStatusNotIn(Long estimateRequestId, Collection<OrderStatus> hidden);

    // 주문 내역: 고객에게 보이는 주문만 최신순 (결제 창이 열렸거나 시간이 지난 시도는 빼고)
    Page<SalesOrder> findByCustomerIdAndStatusNotInOrderByCreatedAtDescIdDesc(Long customerId, Collection<OrderStatus> hidden, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<SalesOrder> findWithLockById(Long id);

    // 결제 마감이 지난 결제 창·입금 대기 주문 (정리 작업)
    List<SalesOrder> findByStatusInAndPayDueAtBefore(Collection<OrderStatus> statuses, LocalDateTime now);

    // 고객·직원에게 보이지 않는 오래된 결제 시도 (정리 작업)
    List<SalesOrder> findByStatusAndCreatedAtBefore(OrderStatus status, LocalDateTime before);

    // 같은 고객이 결제 창을 닫고 다시 [결제하기]를 누르면 예전 장바구니 주문 시도를 찾아 정리한다
    List<SalesOrder> findByCustomerIdAndEstimateRequestIsNullAndStatus(Long customerId, OrderStatus status);

    // 견적의 예전 결제 시도(결제 창이 열린 채 남은 것)를 찾아 정리한다
    List<SalesOrder> findByEstimateRequestIdAndStatus(Long estimateRequestId, OrderStatus status);

    // 결제 창이 열렸거나 입금을 기다리는 견적 주문이 있으면 견적서를 고치거나 다시 결제할 수 없다
    boolean existsByEstimateRequestIdAndStatusIn(Long estimateRequestId, Collection<OrderStatus> statuses);

    // 견적 상세의 [결제하기]/[주문 보기]. 입금 대기·결제 완료 주문은 견적마다 하나뿐이다
    // 탈퇴: 그 고객의 주문을 모두 잠그고 확인한다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<SalesOrder> findWithLockByCustomerIdOrderById(Long customerId);

    // 탈퇴한 고객의 주문 중 보관 기간이 지난 것 (정리 작업)
    List<SalesOrder> findByCustomerIsNullAndCreatedAtBefore(LocalDateTime before);

    // 메뉴의 결제 완료(배송 준비할) 주문 수
    long countByStatus(OrderStatus status);

    Optional<SalesOrder> findFirstByEstimateRequestIdAndStatusIn(Long estimateRequestId, Collection<OrderStatus> statuses);
}
