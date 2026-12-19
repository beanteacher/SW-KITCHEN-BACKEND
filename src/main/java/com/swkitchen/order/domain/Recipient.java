package com.swkitchen.order.domain;

import com.swkitchen.common.security.EncryptedStringConverter;
import com.swkitchen.estimate.domain.Address;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 받는 사람과 배송지. 주문할 때 복사해 두어 배송지를 고치거나 지워도 지난 주문은 그대로다 */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Recipient {

    @Column(name = "recipient_name", nullable = false, length = 50)
    private String name;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "recipient_phone_enc", nullable = false, length = 100)
    private String phone;

    @Embedded
    private Address address;

    @Column(length = 200)
    private String deliveryRequest;

    public static Recipient of(String name, String phone, Address address, String deliveryRequest) {
        Recipient value = new Recipient();
        value.name = name;
        value.phone = phone;
        value.address = address;
        value.deliveryRequest = deliveryRequest;
        return value;
    }
}
