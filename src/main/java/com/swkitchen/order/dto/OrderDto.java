package com.swkitchen.order.dto;

import com.swkitchen.estimate.domain.Address;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.ItemType;
import com.swkitchen.estimate.domain.RequestSheet;
import com.swkitchen.order.domain.Bank;
import com.swkitchen.order.domain.ClaimReason;
import com.swkitchen.order.domain.ClaimStatus;
import com.swkitchen.order.domain.ClaimType;
import com.swkitchen.order.domain.DeliveryMethod;
import com.swkitchen.order.domain.OrderStatus;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.Recipient;
import com.swkitchen.order.domain.RefundAccount;
import com.swkitchen.order.domain.RefundMethod;
import com.swkitchen.order.domain.RefundSource;
import com.swkitchen.order.domain.RefundStatus;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderClaim;
import com.swkitchen.order.domain.SalesOrderClaimItem;
import com.swkitchen.order.domain.SalesOrderItem;
import com.swkitchen.order.domain.SalesOrderRefund;
import com.swkitchen.order.domain.SalesOrderStatusHistory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

public class OrderDto {

    // ── API 요청·응답 ──

    /** 장바구니 주문의 [결제하기]. 수량은 서버가 장바구니에서 읽고, 주문한 사람은 회원 정보에서 복사한다. escrow 는 계좌 입금만 쓰고 카드면 버린다 */
    public record CartOrderRequest(
            @NotEmpty(message = "주문할 상품을 골라 주세요.") @Size(max = 100, message = "한 번에 100개까지 주문할 수 있습니다.") List<@NotNull Long> optionIds,
            @NotNull @Min(1) Long expectedAmount,
            @NotNull(message = "결제 수단을 골라 주세요.") PaymentMethod paymentMethod,
            Boolean escrow,
            @NotBlank(message = "받는 사람을 입력해 주세요.") @Size(max = 20, message = "받는 사람은 20자 이하입니다.") String recipientName,
            @NotNull(message = "휴대폰 번호를 입력해 주세요.") @Pattern(regexp = "^01\\d{8,9}$", message = "휴대폰 번호 형식이 맞지 않습니다.") String recipientPhone,
            @NotNull(message = "주소를 검색해 주세요.") @Pattern(regexp = "^\\d{5}$", message = "우편번호 형식이 맞지 않습니다.") String zipCode,
            @NotBlank(message = "주소를 검색해 주세요.") @Size(max = 200, message = "주소는 200자 이하입니다.") String address,
            @NotBlank(message = "상세 주소를 입력해 주세요.") @Size(max = 50, message = "상세 주소는 50자 이하입니다.") String addressDetail,
            @Size(max = 100, message = "배송 요청 사항은 100자 이하입니다.") String deliveryRequest,
            @Valid SaveAddressRequest saveAddress) {

        public Recipient toRecipient() {
            return Recipient.of(recipientName, recipientPhone, Address.of(zipCode, address, addressDetail), blankToNull(deliveryRequest));
        }

        public boolean usesEscrow() {
            return paymentMethod == PaymentMethod.VIRTUAL_ACCOUNT && Boolean.TRUE.equals(escrow);
        }
    }

    /** 고객 [주문 취소]. version 은 화면이 본 주문의 version. 계좌 입금으로 낸(결제 완료) 주문만 환불 계좌가 필요하다 */
    public record CancelRequest(
            @NotNull Integer version,
            @Valid RefundAccountRequest refundAccount) {
    }

    /** 직원이 이체해 돌려줄 계좌. 은행은 포트원 은행 코드(Bank)만 받고, 계좌 번호는 숫자만 */
    public record RefundAccountRequest(
            @NotNull(message = "은행을 골라 주세요.") Bank bankCode,
            @NotNull(message = "계좌 번호를 입력해 주세요.") @Pattern(regexp = "^\\d{1,20}$", message = "계좌 번호는 숫자만 20자까지 입력해 주세요.") String accountNo,
            @NotBlank(message = "예금주를 입력해 주세요.") @Size(max = 20, message = "예금주는 20자 이하입니다.") String holder) {

        public RefundAccount toRefundAccount() {
            return RefundAccount.of(bankCode, accountNo, holder.strip());
        }
    }

    /** 고객 [반품·교환 신청]. 환불 계좌는 계좌 입금으로 낸 주문의 반품만 쓰고, 그 밖에는 보내도 버린다 */
    public record ClaimRequest(
            @NotNull(message = "반품·교환을 골라 주세요.") ClaimType claimType,
            @NotNull(message = "사유를 선택해 주세요.") ClaimReason reasonType,
            @NotBlank(message = "설명을 입력해 주세요.") @Size(max = 1000, message = "설명은 1,000자 이하입니다.") String reasonDetail,
            @AssertTrue(message = "안내를 확인하고 체크해 주세요.") boolean noticeAgreed,
            @NotEmpty(message = "반품할 상품을 선택해 주세요.") List<@NotNull @Valid ClaimItemRequest> items,
            @Valid RefundAccountRequest refundAccount) {
    }

    public record ClaimItemRequest(
            @NotNull Long orderItemId,
            @NotNull @Min(value = 1, message = "수량은 1개 이상입니다.") Integer quantity) {
    }

    /**
     * 견적 주문의 [결제하기]. 품목·금액은 견적서에서 복사한다.
     * basedOn 은 화면이 본 견적서의 마지막 완료 시각이다. 그 사이 담당자가 다시 완료했으면 거부한다.
     * customAgreed 는 견적서에 주문제작품이 있을 때만 필요하다
     */
    public record EstimateOrderRequest(
            @NotNull Long estimateRequestId,
            @NotNull LocalDateTime basedOn,
            Boolean customAgreed,
            @NotNull(message = "결제 수단을 골라 주세요.") PaymentMethod paymentMethod,
            Boolean escrow,
            @NotBlank(message = "받는 사람을 입력해 주세요.") @Size(max = 20, message = "받는 사람은 20자 이하입니다.") String recipientName,
            @NotNull(message = "휴대폰 번호를 입력해 주세요.") @Pattern(regexp = "^01\\d{8,9}$", message = "휴대폰 번호 형식이 맞지 않습니다.") String recipientPhone,
            @NotNull(message = "주소를 검색해 주세요.") @Pattern(regexp = "^\\d{5}$", message = "우편번호 형식이 맞지 않습니다.") String zipCode,
            @NotBlank(message = "주소를 검색해 주세요.") @Size(max = 200, message = "주소는 200자 이하입니다.") String address,
            @NotBlank(message = "상세 주소를 입력해 주세요.") @Size(max = 50, message = "상세 주소는 50자 이하입니다.") String addressDetail,
            @Size(max = 100, message = "배송 요청 사항은 100자 이하입니다.") String deliveryRequest,
            @Valid SaveAddressRequest saveAddress) {

        public Recipient toRecipient() {
            return Recipient.of(recipientName, recipientPhone, Address.of(zipCode, address, addressDetail), blankToNull(deliveryRequest));
        }

        public boolean usesEscrow() {
            return paymentMethod == PaymentMethod.VIRTUAL_ACCOUNT && Boolean.TRUE.equals(escrow);
        }
    }

    /** "배송지 목록에 저장"을 체크했을 때만 온다. 저장은 결제가 끝날 때 한다 */
    public record SaveAddressRequest(
            @NotBlank(message = "배송지 이름을 입력해 주세요.") @Size(max = 30, message = "배송지 이름은 30자 이하입니다.") String label,
            boolean asDefault) {

        public SalesOrder.SaveAddress toSaveAddress() {
            return new SalesOrder.SaveAddress(label, asDefault);
        }
    }

    /** 결제 창을 열 값. 금액은 서버가 계산한 것만 넘긴다 */
    public record PaymentWindowResponse(
            Long orderId,
            String paymentId,
            String orderName,
            long totalAmount,
            PaymentMethod paymentMethod,
            LocalDateTime payDueAt,
            LocalDateTime virtualAccountDueAt,
            Customer customer,
            boolean escrow,
            List<PaymentProduct> products) {
    }

    /** 구매안전서비스 결제 창이 요구하는 상품 줄. amount 는 단가 */
    public record PaymentProduct(String id, String name, int amount, int quantity) {

        public static PaymentProduct from(SalesOrderItem item) {
            return new PaymentProduct(String.valueOf(item.getLineNo()), item.getItemName(), item.getUnitPrice(), item.getQuantity());
        }
    }

    /** 포트원이 요구하는 구매자 정보 */
    public record Customer(String name, String phone) {
    }

    /**
     * 주문 상세 (고객). 버튼은 화면이 규칙을 따로 계산하지 않고 cancelable·claimable·claimableQty·changeOfMindAllowed 로 정한다.
     * 가격·품명은 주문 때 복사한 값이다
     */
    public record DetailResponse(
            Long id,
            String orderNo,
            OrderStatus status,
            int version,
            LocalDateTime createdAt,
            LocalDateTime paidAt,
            OrderType orderType,
            Long estimateRequestId,
            EstimateName estimateName,
            PaymentMethod paymentMethod,
            boolean escrow,
            long totalAmount,
            long refundedAmount,
            VirtualAccount virtualAccount,
            String recipientName,
            String recipientPhone,
            String zipCode,
            String address,
            String addressDetail,
            String deliveryRequest,
            DeliveryMethod deliveryMethod,
            String courier,
            String trackingNo,
            LocalDateTime deliveredAt,
            LocalDateTime canceledAt,
            String cancelReason,
            List<ItemResponse> items,
            List<ClaimResponse> claims,
            List<RefundResponse> refunds,
            List<StepResponse> steps,
            boolean cancelable,
            boolean claimable) {

        public static DetailResponse of(SalesOrder order, LocalDate today) {
            Recipient recipient = order.getRecipient();
            List<ItemResponse> items = order.getItems().stream()
                .map(item -> ItemResponse.of(item, order.claimableQty(item, today), order.allowsChangeOfMind(item, today)))
                .toList();
            List<ClaimResponse> claims = order.getClaims().stream().map(ClaimResponse::from).toList();
            List<RefundResponse> refunds = order.getRefunds().stream().map(RefundResponse::from).toList();
            List<StepResponse> steps = order.getHistories().stream().map(StepResponse::from).toList();
            return new DetailResponse(
                order.getId(),
                order.getOrderNo(),
                order.getStatus(),
                order.getVersion(),
                order.getCreatedAt(),
                order.getPaidAt(),
                OrderType.of(order),
                order.isEstimateOrder() ? order.getEstimateRequest().getId() : null,
                EstimateName.from(order),
                order.getPaymentMethod(),
                order.isEscrow(),
                order.getTotalAmount(),
                order.getRefundedAmount(),
                VirtualAccount.from(order),
                recipient.getName(),
                recipient.getPhone(),
                recipient.getAddress().getZipCode(),
                recipient.getAddress().getAddress(),
                recipient.getAddress().getAddressDetail(),
                recipient.getDeliveryRequest(),
                order.getDeliveryMethod(),
                order.getCourier(),
                order.getTrackingNo(),
                order.getDeliveredAt(),
                order.getCanceledAt(),
                order.getCancelReason(),
                items,
                claims,
                refunds,
                steps,
                order.isCancelableByCustomer(),
                order.isClaimable(today));
        }
    }

    /** 주문 내역 한 줄. 버튼 줄은 화면이 cancelable·claimable 로 정한다 */
    public record SummaryResponse(
            Long id,
            String orderNo,
            LocalDateTime createdAt,
            String representativeItemName,
            String representativeImageUrl,
            int itemCount,
            long totalAmount,
            OrderStatus status,
            OrderType orderType,
            EstimateName estimateName,
            String courier,
            String trackingNo,
            boolean cancelable,
            boolean claimable) {

        /** 대표 이미지는 첫 카탈로그 품목의 옵션 대표 이미지 (주문제작품만 있으면 없다). urlOf 는 이미지 키에 저장소 주소를 붙인다 */
        public static SummaryResponse of(SalesOrder order, LocalDate today, UnaryOperator<String> urlOf) {
            String imageUrl = order.getItems().stream()
                .filter(item -> item.getProductOption() != null)
                .findFirst()
                .map(item -> urlOf.apply(item.getProductOption().getMainImageKey()))
                .orElse(null);
            return new SummaryResponse(
                order.getId(),
                order.getOrderNo(),
                order.getCreatedAt(),
                order.getItems().get(0).getItemName(),
                imageUrl,
                order.getItems().size(),
                order.getTotalAmount(),
                order.getStatus(),
                OrderType.of(order),
                EstimateName.from(order),
                order.getCourier(),
                order.getTrackingNo(),
                order.isCancelableByCustomer(),
                order.isClaimable(today));
        }
    }

    public enum OrderType {
        CART,
        ESTIMATE;

        static OrderType of(SalesOrder order) {
            return order.isEstimateOrder() ? ESTIMATE : CART;
        }
    }

    /** 화면이 견적 화면과 같은 함수로 견적 이름(가게 이름, 없으면 "상호 미정")을 만드는 재료 */
    public record EstimateName(String storeName, String customerName, String regionSido, String regionSigungu, LocalDateTime createdAt) {

        /** 견적 주문만. 견적 고객이 탈퇴했으면 견적에 고객이 없어 주문한 사람 이름을 쓴다 */
        static EstimateName from(SalesOrder order) {
            if (!order.isEstimateOrder()) {
                return null;
            }
            EstimateRequest request = order.getEstimateRequest();
            RequestSheet sheet = request.getSheet();
            String customerName = request.getCustomer() == null ? order.getOrdererName() : request.getCustomer().getName();
            return new EstimateName(sheet.getStoreName(), customerName, sheet.getRegionSido(), sheet.getRegionSigungu(), request.getCreatedAt());
        }
    }

    /** 계좌 입금일 때만. 기한은 입금 대기일 때만 준다 */
    public record VirtualAccount(String bankName, String accountNo, String holder, LocalDateTime dueAt) {

        static VirtualAccount from(SalesOrder order) {
            if (order.getPaymentMethod() != PaymentMethod.VIRTUAL_ACCOUNT || order.getVbankAccountNo() == null) {
                return null;
            }
            LocalDateTime dueAt = order.getStatus() == OrderStatus.AWAITING_DEPOSIT ? order.getPayDueAt() : null;
            return new VirtualAccount(order.getVbankName(), order.getVbankAccountNo(), order.getVbankHolder(), dueAt);
        }
    }

    public record ItemResponse(
            Long id,
            int lineNo,
            ItemType itemType,
            String itemName,
            String spec,
            int quantity,
            int unitPrice,
            long amount,
            int returnedQty,
            int claimableQty,
            boolean changeOfMindAllowed) {

        static ItemResponse of(SalesOrderItem item, int claimableQty, boolean changeOfMindAllowed) {
            return new ItemResponse(
                item.getId(),
                item.getLineNo(),
                item.getItemType(),
                item.getItemName(),
                item.getSpec(),
                item.getQuantity(),
                item.getUnitPrice(),
                item.amount(),
                item.getReturnedQty(),
                claimableQty,
                changeOfMindAllowed);
        }
    }

    public record ClaimResponse(
            Long id,
            ClaimType claimType,
            ClaimReason reasonType,
            ClaimStatus status,
            String rejectReason,
            LocalDateTime createdAt,
            List<ClaimItemResponse> items) {

        static ClaimResponse from(SalesOrderClaim claim) {
            List<ClaimItemResponse> items = claim.getItems().stream()
                .map(item -> new ClaimItemResponse(item.getOrderItem().getId(), item.getQuantity()))
                .toList();
            return new ClaimResponse(
                claim.getId(),
                claim.getClaimType(),
                claim.getReasonType(),
                claim.getStatus(),
                claim.getRejectReason(),
                claim.getCreatedAt(),
                items);
        }
    }

    public record ClaimItemResponse(Long orderItemId, int quantity) {
    }

    /** 환불 예정(직원이 이체하기 전) / 환불 완료. 환불 계좌는 고객 응답에 주지 않는다 */
    public record RefundResponse(long amount, RefundStatus status, LocalDateTime createdAt, LocalDateTime completedAt) {

        static RefundResponse from(SalesOrderRefund refund) {
            return new RefundResponse(refund.getAmount(), refund.getStatus(), refund.getCreatedAt(), refund.getCompletedAt());
        }
    }

    /** 지난 주문의 [장바구니 담기]. 줄인 품목은 added 에 담은 수량으로, skipped 에 QTY_REDUCED 로 함께 있다. added 가 비면 하나도 못 담았다 */
    public record RecartResponse(List<RecartAdded> added, List<RecartSkipped> skipped) {
    }

    public record RecartAdded(Long orderItemId, String itemName, String spec, int quantity) {
    }

    public record RecartSkipped(Long orderItemId, String itemName, String spec, RecartSkipReason reason) {
    }

    /** UNAVAILABLE: 판매가 끝남(보이는 수량 0). QTY_REDUCED: 장바구니에 담긴 수량까지 더해 살 수 있는 수량을 넘어 줄이거나 담지 않음 */
    public enum RecartSkipReason {
        UNAVAILABLE,
        QTY_REDUCED
    }

    // ── 백오피스 API 요청·응답 ──

    /** 주문 관리 탭 목록. 탭(status)은 보이는 주문 상태 하나. 기간은 주문일 */
    public record AdminSearchRequest(
            @NotNull(message = "탭을 골라 주세요.") OrderStatus status,
            @Size(max = 20, message = "검색어는 20자 이하입니다.") String keyword,
            LocalDate from,
            LocalDate to) {

        public AdminSearchRequest {
            keyword = keyword == null || keyword.isBlank() ? null : keyword.strip();
        }

        @AssertTrue(message = "주문 기간의 시작일이 끝날보다 늦습니다.")
        public boolean isPeriodValid() {
            return from == null || to == null || !from.isAfter(to);
        }

        @AssertTrue(message = "탭을 골라 주세요.")
        public boolean isVisibleStatus() {
            return status == null || !OrderStatus.HIDDEN.contains(status);
        }
    }

    /** [배송 준비 완료]. 견적 주문은 직접 배달만 */
    public record ReadyRequest(
            @NotNull Integer version,
            @NotNull(message = "배송 방법을 골라 주세요.") DeliveryMethod deliveryMethod) {
    }

    /** [운송장 등록]·[운송장 변경]. 택배사 목록은 프론트 설정이고 서버는 글자만 본다 */
    public record TrackingRequest(
            @NotNull Integer version,
            @NotBlank(message = "택배사를 골라 주세요.") @Size(max = 20, message = "택배사를 골라 주세요.") String courier,
            @NotNull(message = "운송장 번호를 숫자로 입력해 주세요.")
            @Pattern(regexp = "^[0-9-]{1,30}$", message = "운송장 번호를 숫자로 입력해 주세요.") String trackingNo) {
    }

    public record VersionRequest(@NotNull Integer version) {
    }

    /** 직원 [주문 취소]. 계좌 입금으로 낸 주문은 고객에게 전화로 받은 환불 계좌가 필요하다 */
    public record StaffCancelRequest(
            @NotNull Integer version,
            @NotBlank(message = "취소 사유를 입력해 주세요.") @Size(max = 500, message = "취소 사유는 500자 이하입니다.") String reason,
            @Valid RefundAccountRequest refundAccount) {
    }

    /** [선택 환불 완료]. 은행에서 이체를 마친 환불 줄 */
    public record RefundCompleteRequest(
            @NotEmpty(message = "환불 완료할 건을 골라 주세요.") @Size(max = 100, message = "한 번에 100건까지 고를 수 있습니다.") List<@NotNull Long> refundIds) {
    }

    /** 주문 관리 한 줄. 상품 칸은 장바구니 주문이면 대표 품명·품목 수, 견적 주문이면 견적 이름 재료로 화면이 만든다 */
    public record AdminSummaryResponse(
            Long id,
            String orderNo,
            LocalDateTime createdAt,
            String ordererName,
            String representativeItemName,
            int itemCount,
            long totalAmount,
            PaymentMethod paymentMethod,
            OrderType orderType,
            EstimateName estimateName,
            String estimateStaffName) {

        public static AdminSummaryResponse from(SalesOrder order) {
            return new AdminSummaryResponse(
                order.getId(),
                order.getOrderNo(),
                order.getCreatedAt(),
                order.getOrdererName(),
                order.getItems().get(0).getItemName(),
                order.getItems().size(),
                order.getTotalAmount(),
                order.getPaymentMethod(),
                OrderType.of(order),
                EstimateName.from(order),
                staffNameOf(order));
        }
    }

    public record CountResponse(long count) {
    }

    public enum RefundKind {
        CANCEL,
        RETURN
    }

    /** [환불 대기] 한 줄. 이체해야 하므로 계좌 번호를 풀어서 준다. 이체 메모는 주문 번호다 */
    public record PendingRefundResponse(
            Long id,
            Long orderId,
            String orderNo,
            String ordererName,
            RefundKind kind,
            long amount,
            Bank bankCode,
            String bankName,
            String accountNo,
            String holder,
            LocalDateTime createdAt,
            LocalDate dueOn) {

        public static PendingRefundResponse from(SalesOrderRefund refund) {
            SalesOrder order = refund.getOrder();
            RefundAccount account = refund.getRefundAccount();
            return new PendingRefundResponse(
                refund.getId(),
                order.getId(),
                order.getOrderNo(),
                order.getOrdererName(),
                refund.getClaim() == null ? RefundKind.CANCEL : RefundKind.RETURN,
                refund.getAmount(),
                account.getBank(),
                account.getBank().getDisplayName(),
                account.getAccountNo(),
                account.getHolder(),
                refund.getCreatedAt(),
                refund.dueOn());
        }
    }

    /** 그 사이 다른 직원이 먼저 끝낸 줄은 skipped 에 담고 건너뛴다 */
    public record RefundCompleteResponse(int completed, List<Long> skipped) {
    }

    /** 반품·교환 상품이 도착한 날 */
    public record ClaimReceiveRequest(@NotNull(message = "도착일을 골라 주세요.") LocalDate receivedOn) {
    }

    /** 반품·교환 [거절] */
    public record ClaimRejectRequest(
            @NotBlank(message = "거절 사유를 입력해 주세요.") @Size(max = 500, message = "거절 사유는 500자 이하입니다.") String reason) {
    }

    /** 반품·교환 관리 한 줄 */
    public record AdminClaimSummaryResponse(
            Long id,
            Long orderId,
            String orderNo,
            LocalDateTime createdAt,
            String ordererName,
            List<ClaimLine> items,
            ClaimType claimType,
            ClaimReason reasonType,
            LocalDate receivedOn,
            LocalDate refundDueOn,
            LocalDateTime processedAt) {

        public static AdminClaimSummaryResponse from(SalesOrderClaim claim) {
            SalesOrder order = claim.getOrder();
            List<ClaimLine> items = claim.getItems().stream()
                .map(item -> new ClaimLine(item.getOrderItem().getItemName(), item.getOrderItem().getSpec(), item.getQuantity()))
                .toList();
            return new AdminClaimSummaryResponse(
                claim.getId(),
                order.getId(),
                order.getOrderNo(),
                claim.getCreatedAt(),
                order.getOrdererName(),
                items,
                claim.getClaimType(),
                claim.getReasonType(),
                claim.getReceivedOn(),
                claim.refundDueOn(),
                claim.getProcessedAt());
        }
    }

    public record ClaimLine(String itemName, String spec, int quantity) {
    }

    /**
     * 반품·교환 신청 상세 (직원). 환불 계좌는 있는지만 주고 번호는 주지 않는다.
     * 품목은 반품이면 환불 금액(단가 × 수량), 교환이면 재고품·중고품의 지금 보이는 수량을 준다
     */
    public record AdminClaimDetailResponse(
            Long id,
            ClaimStatus status,
            ClaimType claimType,
            ClaimReason reasonType,
            String reasonDetail,
            boolean hasRefundAccount,
            LocalDate receivedOn,
            LocalDate refundDueOn,
            LocalDateTime createdAt,
            LocalDateTime processedAt,
            String processedByName,
            String rejectReason,
            Long orderId,
            String orderNo,
            PaymentMethod paymentMethod,
            boolean escrow,
            String ordererName,
            String ordererPhone,
            DeliveryMethod deliveryMethod,
            LocalDateTime deliveredAt,
            String zipCode,
            String address,
            String addressDetail,
            List<AdminClaimItemResponse> items,
            long refundAmount) {

        public static AdminClaimDetailResponse from(SalesOrderClaim claim) {
            SalesOrder order = claim.getOrder();
            Address address = order.getRecipient().getAddress();
            boolean isReturn = claim.getClaimType() == ClaimType.RETURN;
            List<AdminClaimItemResponse> items = claim.getItems().stream()
                .map(item -> AdminClaimItemResponse.of(item, isReturn))
                .toList();
            long refundAmount = isReturn ? claim.getItems().stream().mapToLong(SalesOrderClaimItem::amount).sum() : 0;
            boolean hasRefundAccount = claim.getRefundAccount() != null && claim.getRefundAccount().getBank() != null;
            String processedByName = claim.getProcessedBy() == null ? null : claim.getProcessedBy().getName();
            return new AdminClaimDetailResponse(
                claim.getId(),
                claim.getStatus(),
                claim.getClaimType(),
                claim.getReasonType(),
                claim.getReasonDetail(),
                hasRefundAccount,
                claim.getReceivedOn(),
                claim.refundDueOn(),
                claim.getCreatedAt(),
                claim.getProcessedAt(),
                processedByName,
                claim.getRejectReason(),
                order.getId(),
                order.getOrderNo(),
                order.getPaymentMethod(),
                order.isEscrow(),
                order.getOrdererName(),
                order.getOrdererPhone(),
                order.getDeliveryMethod(),
                order.getDeliveredAt(),
                address.getZipCode(),
                address.getAddress(),
                address.getAddressDetail(),
                items,
                refundAmount);
        }
    }

    /** refundAmount 는 반품일 때만, visibleQty 는 교환이고 재고품·중고품일 때만 */
    public record AdminClaimItemResponse(
            Long orderItemId,
            ItemType itemType,
            String itemName,
            String productCode,
            String spec,
            int quantity,
            int unitPrice,
            Long refundAmount,
            Integer visibleQty) {

        static AdminClaimItemResponse of(SalesOrderClaimItem item, boolean isReturn) {
            SalesOrderItem orderItem = item.getOrderItem();
            boolean stocked = orderItem.getItemType().isStocked();
            Integer visibleQty = !isReturn && stocked ? orderItem.getProductOption().visibleQty() : null;
            return new AdminClaimItemResponse(
                orderItem.getId(),
                orderItem.getItemType(),
                orderItem.getItemName(),
                orderItem.getProductCode(),
                orderItem.getSpec(),
                item.getQuantity(),
                orderItem.getUnitPrice(),
                isReturn ? item.amount() : null,
                visibleQty);
        }
    }

    /** 주문 상세 다음 상태 버튼. 화면은 규칙을 따로 계산하지 않고 이것으로 버튼을 정한다 */
    public enum OrderAction {
        READY,
        TRACKING,
        DELIVER,
        CANCEL
    }

    /** 주문 상세 (직원). 고객 상세에 주문한 사람·상품 코드·견적 담당자·상태 기록·환불 처리 정보를 더하고, 버튼은 actions 로 정한다 */
    public record AdminDetailResponse(
            Long id,
            String orderNo,
            OrderStatus status,
            int version,
            LocalDateTime createdAt,
            LocalDateTime paidAt,
            OrderType orderType,
            Long estimateRequestId,
            EstimateName estimateName,
            String estimateStaffName,
            LocalDateTime customAgreedAt,
            String ordererName,
            String ordererPhone,
            PaymentMethod paymentMethod,
            boolean escrow,
            long totalAmount,
            long refundedAmount,
            VirtualAccount virtualAccount,
            String recipientName,
            String recipientPhone,
            String zipCode,
            String address,
            String addressDetail,
            String deliveryRequest,
            DeliveryMethod deliveryMethod,
            String courier,
            String trackingNo,
            LocalDateTime deliveredAt,
            LocalDateTime canceledAt,
            String canceledByName,
            String cancelReason,
            List<AdminItemResponse> items,
            List<ClaimResponse> claims,
            List<AdminRefundResponse> refunds,
            List<HistoryResponse> history,
            List<OrderAction> actions) {

        public static AdminDetailResponse from(SalesOrder order) {
            Recipient recipient = order.getRecipient();
            List<AdminItemResponse> items = order.getItems().stream().map(AdminItemResponse::from).toList();
            List<ClaimResponse> claims = order.getClaims().stream().map(ClaimResponse::from).toList();
            List<AdminRefundResponse> refunds = order.getRefunds().stream().map(AdminRefundResponse::from).toList();
            List<HistoryResponse> history = order.getHistories().stream().map(HistoryResponse::from).toList();
            String canceledByName = order.getCanceledBy() == null ? null : order.getCanceledBy().getName();
            return new AdminDetailResponse(
                order.getId(),
                order.getOrderNo(),
                order.getStatus(),
                order.getVersion(),
                order.getCreatedAt(),
                order.getPaidAt(),
                OrderType.of(order),
                order.isEstimateOrder() ? order.getEstimateRequest().getId() : null,
                EstimateName.from(order),
                staffNameOf(order),
                order.getCustomAgreedAt(),
                order.getOrdererName(),
                order.getOrdererPhone(),
                order.getPaymentMethod(),
                order.isEscrow(),
                order.getTotalAmount(),
                order.getRefundedAmount(),
                VirtualAccount.from(order),
                recipient.getName(),
                recipient.getPhone(),
                recipient.getAddress().getZipCode(),
                recipient.getAddress().getAddress(),
                recipient.getAddress().getAddressDetail(),
                recipient.getDeliveryRequest(),
                order.getDeliveryMethod(),
                order.getCourier(),
                order.getTrackingNo(),
                order.getDeliveredAt(),
                order.getCanceledAt(),
                canceledByName,
                order.getCancelReason(),
                items,
                claims,
                refunds,
                history,
                actions(order));
        }

        private static List<OrderAction> actions(SalesOrder order) {
            List<OrderAction> actions = new ArrayList<>();
            if (order.canReady()) {
                actions.add(OrderAction.READY);
            }
            if (order.canRegisterTracking()) {
                actions.add(OrderAction.TRACKING);
            }
            if (order.canDeliver()) {
                actions.add(OrderAction.DELIVER);
            }
            if (order.isCancelableByStaff()) {
                actions.add(OrderAction.CANCEL);
            }
            return actions;
        }
    }

    public record AdminItemResponse(
            Long id,
            int lineNo,
            ItemType itemType,
            Long productOptionId,
            String productCode,
            String itemName,
            String spec,
            int quantity,
            int unitPrice,
            long amount,
            int returnedQty) {

        static AdminItemResponse from(SalesOrderItem item) {
            Long optionId = item.getProductOption() == null ? null : item.getProductOption().getId();
            return new AdminItemResponse(
                item.getId(),
                item.getLineNo(),
                item.getItemType(),
                optionId,
                item.getProductCode(),
                item.getItemName(),
                item.getSpec(),
                item.getQuantity(),
                item.getUnitPrice(),
                item.amount(),
                item.getReturnedQty());
        }
    }

    /** 환불 한 줄. 이체할 계좌는 계좌 이체 환불 대기일 때만 준다 (이체가 끝나면 지운다) */
    public record AdminRefundResponse(
            Long id,
            long amount,
            RefundMethod method,
            RefundStatus status,
            String bankName,
            String accountNo,
            String holder,
            RefundSource completedSource,
            String completedByName,
            LocalDateTime createdAt,
            LocalDateTime completedAt) {

        static AdminRefundResponse from(SalesOrderRefund refund) {
            RefundAccount account = refund.getStatus() == RefundStatus.PENDING ? refund.getRefundAccount() : null;
            boolean hasAccount = account != null && account.getBank() != null;
            String completedByName = refund.getCompletedBy() == null ? null : refund.getCompletedBy().getName();
            return new AdminRefundResponse(
                refund.getId(),
                refund.getAmount(),
                refund.getMethod(),
                refund.getStatus(),
                hasAccount ? account.getBank().getDisplayName() : null,
                hasAccount ? account.getAccountNo() : null,
                hasAccount ? account.getHolder() : null,
                refund.getCompletedSource(),
                completedByName,
                refund.getCreatedAt(),
                refund.getCompletedAt());
        }
    }

    /** 고객 진행 단계 막대의 한 단계: 그 상태가 된 일시. 바꾼 직원은 고객에게 보이지 않는다 */
    public record StepResponse(OrderStatus status, LocalDateTime createdAt) {

        static StepResponse from(SalesOrderStatusHistory history) {
            return new StepResponse(history.getStatus(), history.getCreatedAt());
        }
    }

    /** 상태 기록 한 줄. 고객·결제·정리 작업이 바꿨으면 changedByName 이 없다 */
    public record HistoryResponse(OrderStatus status, String changedByName, LocalDateTime createdAt) {

        static HistoryResponse from(SalesOrderStatusHistory history) {
            String changedByName = history.getChangedBy() == null ? null : history.getChangedBy().getName();
            return new HistoryResponse(history.getStatus(), changedByName, history.getCreatedAt());
        }
    }

    private static String staffNameOf(SalesOrder order) {
        if (!order.isEstimateOrder() || order.getEstimateRequest().getStaff() == null) {
            return null;
        }
        return order.getEstimateRequest().getStaff().getName();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
