package com.swkitchen.order.service;

import com.swkitchen.cart.domain.Cart;
import com.swkitchen.cart.domain.CartItem;
import com.swkitchen.cart.repository.CartRepository;
import com.swkitchen.cart.service.CartService;
import com.swkitchen.common.config.ImageProperties;
import com.swkitchen.common.dto.ErrorResponse;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.common.payment.PaymentCancelFailureLogger;
import com.swkitchen.common.payment.PaymentGateway;
import com.swkitchen.common.security.CryptoUtil;
import com.swkitchen.estimate.domain.Estimate;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.EstimateStatus;
import com.swkitchen.estimate.domain.ItemType;
import com.swkitchen.estimate.repository.EstimateRepository;
import com.swkitchen.estimate.repository.EstimateRequestRepository;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.AccountIdentity;
import com.swkitchen.member.domain.DeliveryAddress;
import com.swkitchen.member.repository.AccountIdentityRepository;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.member.repository.DeliveryAddressRepository;
import com.swkitchen.order.domain.ClaimReason;
import com.swkitchen.order.domain.ClaimType;
import com.swkitchen.order.domain.OrderStatus;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.RefundAccount;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderClaim;
import com.swkitchen.order.domain.SalesOrderClaimItem;
import com.swkitchen.order.domain.SalesOrderItem;
import com.swkitchen.order.domain.SalesOrderRefund;
import com.swkitchen.order.domain.SalesOrderStatusHistory;
import com.swkitchen.order.dto.OrderDto;
import com.swkitchen.order.repository.SalesOrderClaimItemRepository;
import com.swkitchen.order.repository.SalesOrderClaimRepository;
import com.swkitchen.order.repository.SalesOrderItemRepository;
import com.swkitchen.order.repository.SalesOrderRefundRepository;
import com.swkitchen.order.repository.SalesOrderRepository;
import com.swkitchen.order.repository.SalesOrderStatusHistoryRepository;
import com.swkitchen.product.domain.ProductOption;
import com.swkitchen.product.repository.ProductOptionRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 고객의 주문. 주문서의 [결제하기]는 주문을 결제 창이 열린 상태로 만들고, 재고품·중고품은 결제가 끝날 때까지 잡아 둔다.
 * 결제는 포트원 결제 창이 받고, 서버는 결제 확인 때 포트원에 직접 물어 판정한다.
 * 주문 내역·상세는 자기 주문만 보고, 다른 고객의 주문이나 보이지 않는 결제 시도는 없는 주문과 같이 답한다
 */
@Service
@Transactional
@RequiredArgsConstructor
public class OrderService {

    /** 결제 번호: "ord" + 32글자. KCP 는 영문·숫자만, 40자까지 받는다 */
    private static final int PAYMENT_ID_BYTES = 16;
    private static final String CUSTOMER_CANCEL_REASON = "고객 주문 취소";
    private static final String ESTIMATE_CANCEL_REASON = "견적 취소";

    private final SalesOrderRepository orderRepository;
    private final SalesOrderItemRepository orderItemRepository;
    private final CartRepository cartRepository;
    private final CartService cartService;
    private final AccountRepository accountRepository;
    private final AccountIdentityRepository identityRepository;
    private final DeliveryAddressRepository addressRepository;
    private final ProductOptionRepository optionRepository;
    private final EstimateRequestRepository estimateRequestRepository;
    private final EstimateRepository estimateRepository;
    private final OrderProperties properties;
    private final ImageProperties imageProperties;
    private final SalesOrderRefundRepository refundRepository;
    private final SalesOrderStatusHistoryRepository historyRepository;
    private final PaymentGateway paymentGateway;
    private final PaymentCancelFailureLogger cancelFailureLogger;
    private final OrderStock orderStock;
    private final SalesOrderClaimRepository claimRepository;
    private final SalesOrderClaimItemRepository claimItemRepository;

    // ponytail: 줄마다 신청·환불을 따로 읽는다 (한 쪽 20줄이면 40번). 느려지면 주문 id 들로 한 번에 읽는다
    @Transactional(readOnly = true)
    public PageResponse<OrderDto.SummaryResponse> searchMine(Long customerId, Pageable pageable) {
        LocalDate today = LocalDate.now();
        return PageResponse.from(orderRepository
            .findByCustomerIdAndStatusNotInOrderByCreatedAtDescIdDesc(customerId, OrderStatus.HIDDEN, pageable)
            .map(order -> OrderDto.SummaryResponse.of(order, today, imageProperties::urlOf)));
    }

    @Transactional(readOnly = true)
    public OrderDto.DetailResponse getMine(Long customerId, Long orderId) {
        return OrderDto.DetailResponse.of(findMine(customerId, orderId), LocalDate.now());
    }

    /**
     * 고객 [주문 취소]. 주문을 잠그고 전액을 돌려준 뒤 주문 취소로 바꾼다. 결제한 견적 주문이면 그 견적도 취소하고,
     * 입금 전이면 견적은 견적 완료로 남아 다시 결제할 수 있다. 다른 처리와 같은 순서로 견적 행을 먼저 잠근다.
     * 입금 대기: 돈이 없어 가상계좌만 닫고 잡아 둔 수량을 되돌린다.
     * 결제 완료: 판매로 넘긴 수량을 재고로 되돌리고, 카드는 포트원 결제 취소로 바로 환불 완료, 계좌 입금은 직원이 이체할 환불 대기.
     * 포트원 호출은 DB 를 다 바꾼 뒤 마지막에 한다. 실패하면 트랜잭션이 되돌아가 주문은 그대로다
     */
    public OrderDto.DetailResponse cancelMine(Long customerId, Long orderId, OrderDto.CancelRequest request) {
        SalesOrder found = findMine(customerId, orderId);
        EstimateRequest estimateRequest = found.isEstimateOrder()
            ? estimateRequestRepository.findWithLockById(found.getEstimateRequest().getId()).orElseThrow()
            : null;
        SalesOrder order = findMineForUpdate(customerId, orderId);
        if (!order.isCancelableByCustomer()) {
            throw new AppException(ErrorCode.ORDER_NOT_CANCELABLE);
        }
        if (order.getVersion() != request.version()) {
            throw new AppException(ErrorCode.ORDER_MODIFIED);
        }
        if (order.needsRefundAccount() && request.refundAccount() == null) {
            throw new AppException(ErrorCode.REFUND_ACCOUNT_REQUIRED);
        }
        if (estimateRequest != null && order.getStatus() == OrderStatus.PAID) {
            // 견적이 잡아 둔 수량은 결제 때 이미 판매로 넘겼다. 재고는 아래 주문 취소가 되돌린다
            estimateRequest.cancel(LocalDateTime.now());
        }
        RefundAccount refundAccount = request.refundAccount() == null ? null : request.refundAccount().toRefundAccount();
        cancelAndRefund(order, null, null, refundAccount);

        return OrderDto.DetailResponse.of(order, LocalDate.now());
    }

    /**
     * 주문 전체를 취소하고 낸 돈을 모두 돌려준다. 고객 취소(staff 없음)와 직원 취소가 함께 쓴다.
     * 입금 대기: 돈이 없어 가상계좌만 닫고 잡아 둔 수량을 되돌린다.
     * 결제 뒤: 판매로 넘긴 수량을 재고로 되돌리고 돈을 돌려준다 (refund).
     * 포트원 호출은 DB 를 다 바꾼 뒤 마지막에 한다. 실패하면 트랜잭션이 되돌아가 주문은 그대로다
     */
    public void cancelAndRefund(SalesOrder order, Account staff, String reason, RefundAccount refundAccount) {
        LocalDateTime now = LocalDateTime.now();
        boolean awaitingDeposit = order.getStatus() == OrderStatus.AWAITING_DEPOSIT;
        if (awaitingDeposit) {
            orderStock.release(order);
        } else {
            orderStock.restock(order);
            order.increaseRefundedAmount(order.getTotalAmount());
        }
        order.cancel(staff, reason, now);
        historyRepository.save(SalesOrderStatusHistory.of(order, staff, now));
        // DB 오류를 포트원을 부르기 전에 드러내고, 응답에 올라간 version 을 담는다
        orderRepository.flush();

        if (awaitingDeposit) {
            paymentGateway.closeVirtualAccount(order.getPortonePaymentId());
        } else {
            refund(order, null, order.getTotalAmount(), refundAccount, staff == null ? CUSTOMER_CANCEL_REASON : reason);
        }
    }

    /**
     * 낸 돈을 돌려준다. 주문 취소와 반품 승인(claim)이 함께 쓴다. 카드는 포트원 결제 취소, 구매안전서비스는 포트원이 refundAccount 로,
     * 그 밖의 계좌 입금은 직원이 refundAccount 로 이체할 환불 대기. 포트원을 부르므로 DB 를 다 바꾼 뒤 마지막에 부른다
     */
    void refund(SalesOrder order, SalesOrderClaim claim, long amount, RefundAccount refundAccount, String reason) {
        if (order.getPaymentMethod() == PaymentMethod.VIRTUAL_ACCOUNT && !order.isEscrow()) {
            refundRepository.save(SalesOrderRefund.transfer(order, claim, amount, refundAccount));
            return;
        }
        PaymentGateway.Cancellation cancellation = order.isEscrow()
            ? paymentGateway.cancelToAccount(order.getPortonePaymentId(), amount, reason, refundAccount)
            : paymentGateway.cancel(order.getPortonePaymentId(), amount, reason);
        String orderNo = order.getOrderNo();
        String paymentId = order.getPortonePaymentId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    cancelFailureLogger.refundNotCommitted(orderNo, paymentId, cancellation.id());
                }
            }
        });
        // 포트원이 처리 중이라고 답하면 환불 대기로 두고, 끝났다는 웹훅이 오면 결제 확인이 완료한다
        refundRepository.save(cancellation.status() == PaymentGateway.CancelStatus.SUCCEEDED
            ? SalesOrderRefund.portOne(order, claim, amount, cancellation.id(), LocalDateTime.now())
            : SalesOrderRefund.portOnePending(order, claim, amount, cancellation.id()));
    }

    /**
     * 직원이 견적을 취소하면 그 견적의 결제 중인 주문도 끝낸다. 결제 창이 열린 시도는 시간 지남으로 두어 뒤늦게 결제되면 결제 확인이 취소하고,
     * 입금 대기는 주문 취소로 바꾸고 가상계좌를 닫는다. 잡아 둔 수량은 견적 취소가 되돌린다. 포트원 호출은 DB 를 다 바꾼 뒤 마지막에 한다
     */
    public void endForCanceledEstimate(Account staff, Long estimateRequestId) {
        LocalDateTime now = LocalDateTime.now();
        orderRepository.findByEstimateRequestIdAndStatus(estimateRequestId, OrderStatus.PAYMENT_PENDING).forEach(SalesOrder::expire);
        List<SalesOrder> awaiting = orderRepository.findByEstimateRequestIdAndStatus(estimateRequestId, OrderStatus.AWAITING_DEPOSIT);
        for (SalesOrder order : awaiting) {
            order.cancel(staff, ESTIMATE_CANCEL_REASON, now);
            historyRepository.save(SalesOrderStatusHistory.of(order, staff, now));
        }
        orderRepository.flush();

        awaiting.forEach(order -> paymentGateway.closeVirtualAccount(order.getPortonePaymentId()));
    }

    /**
     * 탈퇴 전 정리. 배송 완료 전 주문이나 처리 중인 반품·교환 신청이 있으면 막는다.
     * 결제 창이 열린 시도는 시간 지남으로 끝내 뒤늦게 결제되면 결제 확인이 취소하게 하고, 모든 주문에서 고객 번호를 끊는다
     */
    public void detachForWithdrawal(Long customerId) {
        List<SalesOrder> orders = orderRepository.findWithLockByCustomerIdOrderById(customerId);
        if (orders.stream().anyMatch(SalesOrder::blocksWithdrawal)) {
            throw new AppException(ErrorCode.WITHDRAW_ORDER_IN_PROGRESS);
        }
        for (SalesOrder order : orders) {
            if (order.getStatus() == OrderStatus.PAYMENT_PENDING) {
                order.expire();
                orderStock.release(order);
            }
            order.detachCustomer();
        }
    }

    /**
     * 고객 [반품·교환 신청]. 돈과 재고는 움직이지 않고 신청만 남긴다. 환불·재고는 직원이 승인할 때 한다.
     * 주문을 잠가서 두 창에서 함께 신청해도 신청할 수 있는 수량을 넘지 않게 한다
     */
    public OrderDto.DetailResponse claimMine(Long customerId, Long orderId, OrderDto.ClaimRequest request) {
        SalesOrder order = findMineForUpdate(customerId, orderId);
        LocalDate today = LocalDate.now();
        if (!order.isClaimWindowOpen(today)) {
            throw new AppException(ErrorCode.CLAIM_NOT_ALLOWED);
        }
        List<SalesOrderItem> claimItems = findClaimItems(order, request.items());
        checkClaimable(order, claimItems, request, today);
        boolean accountRefund = request.claimType() == ClaimType.RETURN && order.getPaymentMethod() == PaymentMethod.VIRTUAL_ACCOUNT;
        if (accountRefund && request.refundAccount() == null) {
            throw new AppException(ErrorCode.REFUND_ACCOUNT_REQUIRED);
        }

        RefundAccount refundAccount = accountRefund ? request.refundAccount().toRefundAccount() : null;
        SalesOrderClaim claim = claimRepository.save(SalesOrderClaim.create(
            order,
            request.claimType(),
            request.reasonType(),
            request.reasonDetail().strip(),
            refundAccount,
            LocalDateTime.now()));
        for (int i = 0; i < claimItems.size(); i++) {
            claimItemRepository.save(SalesOrderClaimItem.create(claim, claimItems.get(i), request.items().get(i).quantity()));
        }
        return OrderDto.DetailResponse.of(order, today);
    }

    // 이 주문의 품목이 아니거나 같은 품목을 두 번 보내면 화면이 잘못 만든 요청이다
    private static List<SalesOrderItem> findClaimItems(SalesOrder order, List<OrderDto.ClaimItemRequest> requested) {
        Map<Long, SalesOrderItem> itemsById = order.getItems().stream()
            .collect(Collectors.toMap(SalesOrderItem::getId, Function.identity()));
        Set<Long> seen = new HashSet<>();
        List<SalesOrderItem> found = new ArrayList<>();
        List<ErrorResponse.FieldError> errors = new ArrayList<>();
        for (int i = 0; i < requested.size(); i++) {
            Long orderItemId = requested.get(i).orderItemId();
            SalesOrderItem item = itemsById.get(orderItemId);
            if (item == null || !seen.add(orderItemId)) {
                errors.add(new ErrorResponse.FieldError("items[%d].orderItemId".formatted(i), "신청할 수 없는 상품입니다."));
            }
            found.add(item);
        }
        if (!errors.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, errors);
        }
        return found;
    }

    private static void checkClaimable(SalesOrder order, List<SalesOrderItem> items, OrderDto.ClaimRequest request, LocalDate today) {
        boolean changeOfMind = request.reasonType() == ClaimReason.CHANGE_OF_MIND;
        List<ErrorResponse.FieldError> errors = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            SalesOrderItem item = items.get(i);
            int claimableQty = order.claimableQty(item, today);
            String message = null;
            if (changeOfMind && !order.allowsChangeOfMind(item, today)) {
                message = item.getItemType() == ItemType.CUSTOM
                    ? "주문제작품은 단순 변심으로 반품·교환할 수 없습니다"
                    : "단순 변심은 배송 완료일로부터 7일 이내에만 신청할 수 있습니다";
            } else if (request.items().get(i).quantity() > claimableQty) {
                message = "남은 수량 " + claimableQty + "개 - 수량을 줄여 주세요";
            }
            if (message != null) {
                errors.add(new ErrorResponse.FieldError("items[%d].quantity".formatted(i), message));
            }
        }
        if (!errors.isEmpty()) {
            throw new AppException(ErrorCode.CLAIM_NOT_ALLOWED, errors);
        }
    }

    /**
     * 장바구니 주문의 [장바구니 담기]. 상태와 상관없이 품목을 주문 때 수량으로 담는다 (가격은 지금 판매가).
     * 판매가 끝난 품목은 건너뛰고, 살 수 있는 수량을 넘는 품목은 그만큼으로 줄인다.
     * 견적 주문에는 이 기능이 없어 없는 주문과 같이 답한다
     */
    public OrderDto.RecartResponse recartMine(Long customerId, Long orderId) {
        SalesOrder order = findMine(customerId, orderId);
        if (order.isEstimateOrder()) {
            throw new AppException(ErrorCode.ORDER_NOT_FOUND);
        }
        List<OrderDto.RecartAdded> added = new ArrayList<>();
        List<OrderDto.RecartSkipped> skipped = new ArrayList<>();
        for (SalesOrderItem item : order.getItems()) {
            ProductOption option = item.getProductOption();
            if (option.purchasableQty() == 0) {
                skipped.add(new OrderDto.RecartSkipped(item.getId(), item.getItemName(), item.getSpec(), OrderDto.RecartSkipReason.UNAVAILABLE));
                continue;
            }
            int quantity = cartService.addUpToPurchasable(customerId, option, item.getQuantity());
            if (quantity > 0) {
                added.add(new OrderDto.RecartAdded(item.getId(), item.getItemName(), item.getSpec(), quantity));
            }
            if (quantity < item.getQuantity()) {
                skipped.add(new OrderDto.RecartSkipped(item.getId(), item.getItemName(), item.getSpec(), OrderDto.RecartSkipReason.QTY_REDUCED));
            }
        }
        return new OrderDto.RecartResponse(added, skipped);
    }

    // 취소·신청처럼 주문을 바꾸는 요청은 잠근 뒤 판단한다
    private SalesOrder findMineForUpdate(Long customerId, Long orderId) {
        return orderRepository.findWithLockById(orderId)
            .filter(order -> order.getCustomer() != null && order.getCustomer().getId().equals(customerId))
            .filter(order -> !OrderStatus.HIDDEN.contains(order.getStatus()))
            .orElseThrow(() -> new AppException(ErrorCode.ORDER_NOT_FOUND));
    }

    private SalesOrder findMine(Long customerId, Long orderId) {
        return orderRepository.findByIdAndCustomerId(orderId, customerId)
            .filter(order -> !OrderStatus.HIDDEN.contains(order.getStatus()))
            .orElseThrow(() -> new AppException(ErrorCode.ORDER_NOT_FOUND));
    }

    /**
     * 장바구니에서 고른 품목으로 주문을 만든다. 하나라도 실패하면 주문을 만들지 않는다.
     * 확인 순서: 고른 품목이 장바구니에 있나 → 구매할 수 없게 된 품목 → 금액이 바뀌었나 → 남은 수량
     */
    public OrderDto.PaymentWindowResponse createCartOrder(Long accountId, OrderDto.CartOrderRequest request) {
        Account customer = accountRepository.findById(accountId).orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
        LocalDateTime now = LocalDateTime.now();
        List<Line> lines = selectedLines(accountId, request.optionIds());

        // 결제 창을 닫고 다시 누른 경우 예전 시도가 잡은 수량을 검사보다 먼저 되돌린다. 그래야 남은 수량 1 인 중고품을
        // 자기 예전 시도에 막히지 않고 바로 다시 살 수 있다. 검사에서 실패하면 트랜잭션과 함께 이것도 되돌아간다.
        // 예전 시도와 이번 품목의 옵션을 한 번에 id 순서로 잠가 다른 주문·견적과 교착하지 않게 한다
        List<SalesOrder> previous = orderRepository.findByCustomerIdAndEstimateRequestIsNullAndStatus(accountId, OrderStatus.PAYMENT_PENDING);
        Map<Long, ProductOption> locked = lockStocked(previous, lines);
        previous.forEach(order -> {
            order.expire();
            changeReserved(order, locked, -1);
        });

        checkPurchasable(lines);
        long total = lines.stream().mapToLong(Line::amount).sum();
        if (total != request.expectedAmount()) {
            throw new AppException(ErrorCode.ORDER_AMOUNT_CHANGED);
        }
        checkStock(lines, locked);
        checkAddressLimit(accountId, request.saveAddress());

        String ordererPhone = ordererPhone(accountId);
        SalesOrder order = orderRepository.save(SalesOrder.create(
            customer,
            ordererPhone,
            null,
            request.toRecipient(),
            request.saveAddress() == null ? null : request.saveAddress().toSaveAddress(),
            total,
            request.paymentMethod(),
            "ord" + CryptoUtil.randomHex(PAYMENT_ID_BYTES),
            properties.cardDueAt(now)));
        for (int i = 0; i < lines.size(); i++) {
            CartItem item = lines.get(i).item();
            orderItemRepository.save(SalesOrderItem.catalog(order, i + 1, item.getProductOption(), item.getQuantity()));
        }
        if (request.usesEscrow()) {
            order.useEscrow();
        }
        changeReserved(order, locked, +1);
        return paymentWindow(order, customer, ordererPhone, now);
    }

    /**
     * 견적 주문의 [결제하기]. 견적서 품목과 단가를 그대로 복사한다. 재고품·중고품은 견적 완료 때 이미 잡아 두어 다시 잡지 않는다.
     * 견적 행을 먼저 잠가, 담당자의 [견적 완료]와 겹치지 않고 한 견적에 진행 중인 주문이 하나뿐이게 한다
     */
    public OrderDto.PaymentWindowResponse createEstimateOrder(Long accountId, OrderDto.EstimateOrderRequest request) {
        Account customer = accountRepository.findById(accountId).orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
        EstimateRequest estimateRequest = estimateRequestRepository.findWithLockByIdAndCustomerId(request.estimateRequestId(), accountId)
            .orElseThrow(() -> new AppException(ErrorCode.ESTIMATE_NOT_FOUND));
        if (estimateRequest.getStatus() != EstimateStatus.QUOTED) {
            throw new AppException(ErrorCode.ESTIMATE_NOT_PAYABLE);
        }
        // 결제 창을 닫고 다시 누른 예전 시도는 정리한다. 입금을 기다리는 주문이 있으면 새로 결제하지 않는다
        orderRepository.findByEstimateRequestIdAndStatus(estimateRequest.getId(), OrderStatus.PAYMENT_PENDING).forEach(SalesOrder::expire);
        if (orderRepository.existsByEstimateRequestIdAndStatusIn(estimateRequest.getId(), Set.of(OrderStatus.AWAITING_DEPOSIT))) {
            throw new AppException(ErrorCode.ESTIMATE_NOT_PAYABLE);
        }
        Estimate estimate = estimateRepository.findByEstimateRequestId(estimateRequest.getId())
            .orElseThrow(() -> new IllegalStateException("견적 완료인데 견적서가 없습니다: " + estimateRequest.getId()));
        if (!estimate.lastCompletedAt().equals(request.basedOn())) {
            throw new AppException(ErrorCode.ESTIMATE_MODIFIED);
        }
        boolean hasCustomItem = estimate.getItems().stream().anyMatch(line -> line.getItemType() == ItemType.CUSTOM);
        if (hasCustomItem && !Boolean.TRUE.equals(request.customAgreed())) {
            throw new AppException(ErrorCode.CUSTOM_AGREEMENT_REQUIRED);
        }
        checkAddressLimit(accountId, request.saveAddress());

        LocalDateTime now = LocalDateTime.now();
        String ordererPhone = ordererPhone(accountId);
        SalesOrder order = orderRepository.save(SalesOrder.create(
            customer,
            ordererPhone,
            estimateRequest,
            request.toRecipient(),
            request.saveAddress() == null ? null : request.saveAddress().toSaveAddress(),
            estimate.getTotalAmount(),
            request.paymentMethod(),
            "ord" + CryptoUtil.randomHex(PAYMENT_ID_BYTES),
            properties.cardDueAt(now)));
        estimate.getItems().forEach(line -> orderItemRepository.save(SalesOrderItem.fromEstimate(order, line)));
        if (hasCustomItem) {
            order.agreeCustom(now);
        }
        if (request.usesEscrow()) {
            order.useEscrow();
        }
        return paymentWindow(order, customer, ordererPhone, now);
    }

    private void checkAddressLimit(Long accountId, OrderDto.SaveAddressRequest saveAddress) {
        if (saveAddress != null && addressRepository.countByAccountId(accountId) >= DeliveryAddress.MAX_PER_CUSTOMER) {
            throw new AppException(ErrorCode.ADDRESS_LIMIT_EXCEEDED);
        }
    }

    /** 주문한 사람 번호는 화면에서 받지 않고 본인확인한 번호를 복사한다 */
    private String ordererPhone(Long accountId) {
        return identityRepository.findById(accountId)
            .map(AccountIdentity::getPhone)
            .orElseThrow(() -> new IllegalStateException("고객 계정에 본인확인 정보가 없습니다: " + accountId));
    }

    /** 장바구니에서 고른 줄. 장바구니 순서대로이고, 장바구니에 없는 옵션은 건너뛴다 (다른 창에서 이미 주문했을 수 있다) */
    private List<Line> selectedLines(Long accountId, List<Long> optionIds) {
        Map<Long, Integer> indexOf = new HashMap<>();
        for (int i = optionIds.size() - 1; i >= 0; i--) {
            indexOf.put(optionIds.get(i), i);
        }
        List<Line> lines = cartRepository.findByAccountId(accountId)
            .map(Cart::getItems)
            .orElse(List.of())
            .stream()
            .filter(item -> indexOf.containsKey(item.getProductOption().getId()))
            .map(item -> new Line(indexOf.get(item.getProductOption().getId()), item))
            .toList();
        if (lines.isEmpty()) {
            throw new AppException(ErrorCode.ORDER_CART_EMPTY);
        }
        return lines;
    }

    /** 보이는 수량이 0 이 된 재고품·중고품. 지운 제품은 장바구니 줄도 함께 지워져 여기 오지 않는다 */
    private static void checkPurchasable(List<Line> lines) {
        List<ErrorResponse.FieldError> errors = lines.stream()
            .filter(line -> line.option().purchasableQty() == 0)
            .map(line -> new ErrorResponse.FieldError(line.field(), line.option().getProduct().getName()))
            .toList();
        if (!errors.isEmpty()) {
            throw new AppException(ErrorCode.ORDER_ITEM_UNAVAILABLE, errors);
        }
    }

    /** 잠근 옵션으로 다시 본다. 로그인 때 합쳐 99개를 넘은 신제품 줄도 여기서 막힌다 */
    private static void checkStock(List<Line> lines, Map<Long, ProductOption> locked) {
        List<ErrorResponse.FieldError> errors = new ArrayList<>();
        for (Line line : lines) {
            ProductOption option = locked.get(line.option().getId());
            int max = option.purchasableQty();
            if (line.item().getQuantity() > max) {
                String message = option.visibleQty() == null || max == ProductOption.MAX_ORDER_QTY
                    ? "%d개까지 주문할 수 있습니다".formatted(ProductOption.MAX_ORDER_QTY)
                    : "남은 수량 %d".formatted(max);
                errors.add(new ErrorResponse.FieldError(line.field(), message));
            }
        }
        if (!errors.isEmpty()) {
            throw new AppException(ErrorCode.ORDER_STOCK_SHORT, errors);
        }
    }

    /**
     * 옵션을 읽기 전에 잠근다. 잠그기 전에 읽어 두면 기다리는 동안 다른 주문이 바꾼 수량을 모른 채 저장하려다 실패한다.
     * 그래서 이번 품목은 판매 구분을 보지 않고 모두 잠근다 (옵션 id 는 읽지 않고도 안다)
     */
    private Map<Long, ProductOption> lockStocked(List<SalesOrder> previous, List<Line> lines) {
        Set<Long> ids = new TreeSet<>();
        previous.forEach(order -> order.getItems().stream()
            .filter(item -> item.getItemType().isStocked())
            .forEach(item -> ids.add(item.getProductOption().getId())));
        lines.forEach(line -> ids.add(line.option().getId()));
        return optionRepository.findWithLockByIdInOrderById(ids).stream()
            .collect(Collectors.toMap(ProductOption::getId, Function.identity()));
    }

    /** 주문의 재고품·중고품 수량만큼 잡아 두거나(+1) 되돌린다(-1) */
    private static void changeReserved(SalesOrder order, Map<Long, ProductOption> locked, int sign) {
        for (SalesOrderItem item : order.getItems()) {
            if (item.getItemType().isStocked()) {
                locked.get(item.getProductOption().getId()).changeReservedQty(sign * item.getQuantity());
            }
        }
    }

    private OrderDto.PaymentWindowResponse paymentWindow(SalesOrder order, Account customer, String phone, LocalDateTime now) {
        List<SalesOrderItem> items = order.getItems();
        String orderName = items.get(0).getItemName() + (items.size() > 1 ? " 외 %d건".formatted(items.size() - 1) : "");
        LocalDateTime depositDueAt = order.getPaymentMethod() == PaymentMethod.VIRTUAL_ACCOUNT
            ? properties.depositDueAt(now.toLocalDate(), order.isEstimateOrder())
            : null;
        return new OrderDto.PaymentWindowResponse(
            order.getId(),
            order.getPortonePaymentId(),
            orderName,
            order.getTotalAmount(),
            order.getPaymentMethod(),
            order.getPayDueAt(),
            depositDueAt,
            new OrderDto.Customer(customer.getName(), phone),
            order.isEscrow(),
            items.stream().map(OrderDto.PaymentProduct::from).toList());
    }

    /** 장바구니에서 고른 한 줄과 요청 optionIds 안의 자리 (오류를 그 줄에 붙인다) */
    private record Line(int index, CartItem item) {

        ProductOption option() {
            return item.getProductOption();
        }

        long amount() {
            return (long) item.getProductOption().getPrice().getSalePrice() * item.getQuantity();
        }

        String field() {
            return "optionIds[%d]".formatted(index);
        }
    }
}
