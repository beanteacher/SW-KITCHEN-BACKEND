package com.swkitchen.order.service;

import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.common.payment.PaymentGateway;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.ClaimStatus;
import com.swkitchen.order.domain.ClaimType;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.RefundAccount;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderClaim;
import com.swkitchen.order.domain.SalesOrderClaimItem;
import com.swkitchen.order.domain.SalesOrderRefund;
import com.swkitchen.order.dto.OrderDto;
import com.swkitchen.order.repository.SalesOrderClaimRepository;
import com.swkitchen.order.repository.SalesOrderRefundRepository;
import com.swkitchen.order.repository.SalesOrderRepository;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 백오피스 반품·교환 관리. 담당자·관리자가 같은 목록을 보고 처리한다 */
@Service
@Transactional
@RequiredArgsConstructor
public class AdminClaimService {

    private static final String RETURN_REASON = "반품 승인";

    private final SalesOrderClaimRepository claimRepository;
    private final SalesOrderRepository orderRepository;
    private final SalesOrderRefundRepository refundRepository;
    private final AccountRepository accountRepository;
    private final OrderStock orderStock;
    private final PaymentGateway paymentGateway;

    /** 신청 탭은 먼저 온 신청부터, 승인·거절 탭은 최근 처리순 */
    @Transactional(readOnly = true)
    public PageResponse<OrderDto.AdminClaimSummaryResponse> search(ClaimStatus status, Pageable pageable) {
        Page<SalesOrderClaim> claims = status == ClaimStatus.REQUESTED
            ? claimRepository.findByStatusOrderByCreatedAtAscIdAsc(status, pageable)
            : claimRepository.findByStatusOrderByProcessedAtDescIdDesc(status, pageable);
        return PageResponse.from(claims.map(OrderDto.AdminClaimSummaryResponse::from));
    }

    @Transactional(readOnly = true)
    public OrderDto.CountResponse countRequested() {
        return new OrderDto.CountResponse(claimRepository.countByStatus(ClaimStatus.REQUESTED));
    }

    @Transactional(readOnly = true)
    public OrderDto.AdminClaimDetailResponse get(Long id) {
        SalesOrderClaim claim = claimRepository.findById(id).orElseThrow(() -> new AppException(ErrorCode.CLAIM_NOT_FOUND));
        return OrderDto.AdminClaimDetailResponse.from(claim);
    }

    /**
     * 승인. 반품은 품목 금액을 돌려주고(카드는 포트원 부분 취소, 계좌 입금은 환불 대기) 돌아온 재고품·중고품을 재고로 되돌린다.
     * 교환은 돈이 오가지 않고, 보낼 재고품·중고품의 보이는 수량이 모자라면 승인하지 않는다.
     * 포트원 호출은 DB 를 다 바꾼 뒤 마지막에 한다. 실패하면 트랜잭션이 되돌아가 신청은 신청 상태 그대로다
     */
    public OrderDto.AdminClaimDetailResponse approve(Long staffId, Long id) {
        SalesOrderClaim claim = lockRequested(id);
        Account staff = accountRepository.getReferenceById(staffId);
        LocalDateTime now = LocalDateTime.now();
        if (claim.getClaimType() == ClaimType.EXCHANGE) {
            if (!orderStock.canExchange(claim)) {
                throw new AppException(ErrorCode.CLAIM_STOCK_SHORT);
            }
            claim.approve(staff, now);
            claimRepository.flush();
            return OrderDto.AdminClaimDetailResponse.from(claim);
        }

        SalesOrder order = claim.getOrder();
        long amount = claim.getItems().stream().mapToLong(SalesOrderClaimItem::amount).sum();
        RefundAccount refundAccount = claim.getRefundAccount();
        orderStock.restockReturned(claim);
        claim.getItems().forEach(item -> item.getOrderItem().addReturned(item.getQuantity()));
        order.increaseRefundedAmount(amount);
        claim.approve(staff, now);
        // DB 오류를 포트원을 부르기 전에 드러낸다
        claimRepository.flush();

        if (order.getPaymentMethod() == PaymentMethod.VIRTUAL_ACCOUNT) {
            refundRepository.save(SalesOrderRefund.transfer(order, claim, amount, refundAccount));
        } else {
            PaymentGateway.Cancellation cancellation = paymentGateway.cancel(order.getPortonePaymentId(), amount, RETURN_REASON);
            refundRepository.save(OrderService.cardRefund(order, claim, amount, cancellation, now));
        }
        return OrderDto.AdminClaimDetailResponse.from(claim);
    }

    /** 거절. 환불·재고는 그대로이고 사유는 고객 주문 상세에 보인다 */
    public OrderDto.AdminClaimDetailResponse reject(Long staffId, Long id, OrderDto.ClaimRejectRequest request) {
        SalesOrderClaim claim = lockRequested(id);
        claim.reject(accountRepository.getReferenceById(staffId), request.reason(), LocalDateTime.now());
        claimRepository.flush();

        return OrderDto.AdminClaimDetailResponse.from(claim);
    }

    /**
     * 신청을 잠그고 이미 처리됐으면 거부한 뒤 주문을 잠근다. 두 직원이 함께 눌러도 한 번만 처리되고,
     * 주문의 환불 금액·반품 수량은 고객 신청·직원 취소와 겹치지 않게 주문 잠금 아래서 바꾼다
     */
    private SalesOrderClaim lockRequested(Long id) {
        SalesOrderClaim claim = claimRepository.findWithLockById(id).orElseThrow(() -> new AppException(ErrorCode.CLAIM_NOT_FOUND));
        if (claim.getStatus() != ClaimStatus.REQUESTED) {
            throw new AppException(ErrorCode.CLAIM_ALREADY_PROCESSED);
        }
        orderRepository.findWithLockById(claim.getOrder().getId());
        return claim;
    }
}
