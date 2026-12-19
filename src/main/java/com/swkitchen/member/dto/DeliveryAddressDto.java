package com.swkitchen.member.dto;

import com.swkitchen.estimate.domain.Address;
import com.swkitchen.member.domain.DeliveryAddress;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class DeliveryAddressDto {

    // ── API 요청·응답 ──

    /** 처음 저장하는 배송지는 isDefault 와 상관없이 기본이 된다 */
    public record CreateRequest(
            @NotBlank(message = "배송지 이름을 입력해 주세요.") @Size(max = 30, message = "배송지 이름은 30자 이하입니다.") String label,
            @NotBlank(message = "받는 사람을 입력해 주세요.") @Size(max = 20, message = "받는 사람은 20자 이하입니다.") String recipientName,
            @NotNull(message = "휴대폰 번호를 입력해 주세요.") @Pattern(regexp = "^01\\d{8,9}$", message = "휴대폰 번호 형식이 맞지 않습니다.") String recipientPhone,
            @NotNull(message = "주소를 검색해 주세요.") @Pattern(regexp = "^\\d{5}$", message = "우편번호 형식이 맞지 않습니다.") String zipCode,
            @NotBlank(message = "주소를 검색해 주세요.") @Size(max = 200, message = "주소는 200자 이하입니다.") String address,
            @NotBlank(message = "상세 주소를 입력해 주세요.") @Size(max = 50, message = "상세 주소는 50자 이하입니다.") String addressDetail,
            boolean isDefault) {

        public Address toAddress() {
            return Address.of(zipCode, address, addressDetail);
        }
    }

    /** 기본 배송지 바꾸기는 따로 있어 isDefault 를 받지 않는다 */
    public record UpdateRequest(
            @NotBlank(message = "배송지 이름을 입력해 주세요.") @Size(max = 30, message = "배송지 이름은 30자 이하입니다.") String label,
            @NotBlank(message = "받는 사람을 입력해 주세요.") @Size(max = 20, message = "받는 사람은 20자 이하입니다.") String recipientName,
            @NotNull(message = "휴대폰 번호를 입력해 주세요.") @Pattern(regexp = "^01\\d{8,9}$", message = "휴대폰 번호 형식이 맞지 않습니다.") String recipientPhone,
            @NotNull(message = "주소를 검색해 주세요.") @Pattern(regexp = "^\\d{5}$", message = "우편번호 형식이 맞지 않습니다.") String zipCode,
            @NotBlank(message = "주소를 검색해 주세요.") @Size(max = 200, message = "주소는 200자 이하입니다.") String address,
            @NotBlank(message = "상세 주소를 입력해 주세요.") @Size(max = 50, message = "상세 주소는 50자 이하입니다.") String addressDetail) {

        public Address toAddress() {
            return Address.of(zipCode, address, addressDetail);
        }
    }

    public record Response(
            Long id,
            String label,
            String recipientName,
            String recipientPhone,
            String zipCode,
            String address,
            String addressDetail,
            boolean isDefault) {

        public static Response from(DeliveryAddress value) {
            return new Response(
                value.getId(),
                value.getLabel(),
                value.getRecipientName(),
                value.getRecipientPhone(),
                value.getAddress().getZipCode(),
                value.getAddress().getAddress(),
                value.getAddress().getAddressDetail(),
                value.isDefaultAddress());
        }
    }
}
