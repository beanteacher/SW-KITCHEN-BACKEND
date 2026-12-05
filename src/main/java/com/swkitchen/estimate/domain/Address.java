package com.swkitchen.estimate.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 설치 주소. 요청서에는 고객이 쓴 값, 견적서에는 현장에서 확인한 값을 둔다 */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Address {

    @Column(nullable = false, columnDefinition = "char(5)")
    private String zipCode;

    @Column(nullable = false, length = 200)
    private String address;

    @Column(nullable = false, length = 100)
    private String addressDetail;

    public static Address of(String zipCode, String address, String addressDetail) {
        Address value = new Address();
        value.zipCode = zipCode;
        value.address = address;
        value.addressDetail = addressDetail;
        return value;
    }
}
