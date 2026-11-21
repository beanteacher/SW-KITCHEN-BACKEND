package com.swkitchen.estimate.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 진행 상태. 값을 더하면 ck_estimate_request_status 를 바꾸는 마이그레이션도 같이 배포한다 */
@Getter
@RequiredArgsConstructor
public enum EstimateStatus {

    REQUESTED("견적 요청"),
    ASSIGNED("담당자 배정"),
    QUOTED("견적 완료"),
    ORDERED("주문 완료"),
    CANCELED("취소");

    private final String displayName;
}
