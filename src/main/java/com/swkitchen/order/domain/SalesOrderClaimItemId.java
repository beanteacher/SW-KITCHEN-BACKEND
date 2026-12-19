package com.swkitchen.order.domain;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 신청 품목의 키. 한 신청에 같은 주문 품목은 한 줄뿐이다 */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class SalesOrderClaimItemId implements Serializable {

    private Long claimId;

    private Long orderItemId;
}
