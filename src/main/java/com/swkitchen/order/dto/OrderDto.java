package com.swkitchen.order.dto;

import com.swkitchen.estimate.domain.Address;
import com.swkitchen.estimate.domain.ItemType;
import com.swkitchen.order.domain.ClaimReason;
import com.swkitchen.order.domain.ClaimStatus;
import com.swkitchen.order.domain.ClaimType;
import com.swkitchen.order.domain.DeliveryMethod;
import com.swkitchen.order.domain.OrderStatus;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.Recipient;
import com.swkitchen.order.domain.RefundStatus;
import com.swkitchen.order.domain.SalesOrder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

public class OrderDto {

    // ── API 요청·응답 ──

    /** 장바구니 주문의 [결제하기]. 수량은 서버가 장바구니에서 읽고, 주문한 사람은 회원 정보에서 복사한다 */
    public record CartOrderRequest(
            @NotEmpty(message = "주문할 상품을 골라 주세요.") @Size(max = 100, message = "한 번에 100개까지 주문할 수 있습니다.") List<@NotNull Long> optionIds,
            @NotNull @Min(1) Long expectedAmount,
            @NotNull(message = "결제 수단을 골라 주세요.") PaymentMethod paymentMethod,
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
    }

    /**
     * 견적 주문의 [결제하기]. 품목·금액은 견적서에서 복사한다.
     * basedOn 은 화면이 본 견적서의 마지막 완료 시각이다. 그 사이 담당자가 다시 완료했으면 거부한다
     */
    public record EstimateOrderRequest(
            @NotNull Long estimateRequestId,
            @NotNull LocalDateTime basedOn,
            @NotNull(message = "결제 수단을 골라 주세요.") PaymentMethod paymentMethod,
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
            Customer customer) {
    }

    /** 포트원이 요구하는 구매자 정보 */
    public record Customer(String name, String phone) {
    }

    /**
     * 주문 상세 (고객). 버튼은 화면이 규칙을 따로 계산하지 않고 cancelable·claimable·claimableQty 로 정한다.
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
            boolean cancelable,
            boolean claimable) {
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
    }

    public enum OrderType {
        CART,
        ESTIMATE
    }

    /** 화면이 견적 화면과 같은 함수로 견적 이름(가게 이름, 없으면 "상호 미정")을 만드는 재료 */
    public record EstimateName(String storeName, String customerName, String regionSido, String regionSigungu, LocalDateTime createdAt) {
    }

    /** 계좌 입금일 때만. 기한은 입금 대기일 때만 준다 */
    public record VirtualAccount(String bankName, String accountNo, String holder, LocalDateTime dueAt) {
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
            int claimableQty) {
    }

    public record ClaimResponse(
            Long id,
            ClaimType claimType,
            ClaimReason reasonType,
            ClaimStatus status,
            String rejectReason,
            LocalDateTime createdAt,
            List<ClaimItemResponse> items) {
    }

    public record ClaimItemResponse(Long orderItemId, int quantity) {
    }

    /** 환불 예정(직원이 이체하기 전) / 환불 완료. 환불 계좌는 고객 응답에 주지 않는다 */
    public record RefundResponse(long amount, RefundStatus status, LocalDateTime createdAt, LocalDateTime completedAt) {
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
