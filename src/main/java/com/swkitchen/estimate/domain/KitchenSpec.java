package com.swkitchen.estimate.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 평수·가스·전기. 요청서에는 고객이 짐작한 값, 견적서에는 현장에서 확인한 값을 둔다 */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class KitchenSpec {

    @Column(nullable = false, precision = 5, scale = 1)
    private BigDecimal storeArea;

    @Column(nullable = false, precision = 5, scale = 1)
    private BigDecimal kitchenArea;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private GasType gasType;

    // 고객이 "미확인"을 고른 UNKNOWN 과 비워 둔 null 은 다르다
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private PowerType powerType;

    public static KitchenSpec of(BigDecimal storeArea, BigDecimal kitchenArea, GasType gasType, PowerType powerType) {
        KitchenSpec value = new KitchenSpec();
        value.storeArea = storeArea;
        value.kitchenArea = kitchenArea;
        value.gasType = gasType;
        value.powerType = powerType;
        return value;
    }
}
