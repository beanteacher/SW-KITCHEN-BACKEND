package com.swkitchen.order.dto;

import com.swkitchen.estimate.domain.Address;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.Recipient;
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

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
