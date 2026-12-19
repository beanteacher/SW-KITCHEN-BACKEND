package com.swkitchen.member.domain;

import com.swkitchen.common.security.EncryptedStringConverter;
import com.swkitchen.estimate.domain.Address;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 고객이 저장한 배송지. 프랜차이즈처럼 여러 지점으로 받는 고객이 주문서에서 골라 보낸다.
 * 주문은 주소를 복사해 두므로 배송지를 고치거나 지워도 지난 주문은 그대로다
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeliveryAddress {

    public static final int MAX_PER_CUSTOMER = 20;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false, updatable = false)
    private Account account;

    @Column(nullable = false, length = 30)
    private String label;

    @Column(nullable = false, length = 50)
    private String recipientName;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "recipient_phone_enc", nullable = false, length = 100)
    private String recipientPhone;

    @Embedded
    private Address address;

    // 한 고객에 기본은 하나뿐이다. DB 가 기본 줄에만 고객 번호를 채운 칸의 유니크로 막는다
    @Column(name = "is_default", nullable = false)
    private boolean defaultAddress;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    public static DeliveryAddress create(
            Account account,
            String label,
            String recipientName,
            String recipientPhone,
            Address address,
            boolean defaultAddress) {
        DeliveryAddress value = new DeliveryAddress();
        value.account = account;
        value.label = label;
        value.recipientName = recipientName;
        value.recipientPhone = recipientPhone;
        value.address = address;
        value.defaultAddress = defaultAddress;
        return value;
    }

    public void change(String label, String recipientName, String recipientPhone, Address address) {
        this.label = label;
        this.recipientName = recipientName;
        this.recipientPhone = recipientPhone;
        this.address = address;
    }

    /** 기본을 바꿀 때는 예전 기본을 먼저 풀고 저장한 뒤 새 기본을 정한다. 거꾸로 하면 잠깐 둘이 되어 유니크에 걸린다 */
    public void makeDefault() {
        this.defaultAddress = true;
    }

    public void unsetDefault() {
        this.defaultAddress = false;
    }
}
