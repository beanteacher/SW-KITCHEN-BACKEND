package com.swkitchen.order.domain;

import com.swkitchen.common.security.EncryptedStringConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 계좌 입금으로 낸 돈을 직원이 이체해 돌려줄 고객 계좌. 이체가 끝나면 지우므로 비어 있을 수 있다.
 * 반품 신청과 환불 줄이 같은 칸 이름으로 둔다
 */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefundAccount {

    @Enumerated(EnumType.STRING)
    @Column(name = "refund_bank_code", length = 30)
    private Bank bank;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "refund_account_no_enc", length = 100)
    private String accountNo;

    @Column(name = "refund_holder", length = 50)
    private String holder;

    public static RefundAccount of(Bank bank, String accountNo, String holder) {
        RefundAccount value = new RefundAccount();
        value.bank = bank;
        value.accountNo = accountNo;
        value.holder = holder;
        return value;
    }
}
