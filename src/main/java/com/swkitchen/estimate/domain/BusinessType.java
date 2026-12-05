package com.swkitchen.estimate.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 고객이 견적을 요청할 때 고르는 업종. 값을 더하면 ck_estimate_request_business_type 도 바꾼다 */
@Getter
@RequiredArgsConstructor
public enum BusinessType {

    KOREAN("한식"),
    CHINESE("중식"),
    JAPANESE("일식"),
    WESTERN("양식"),
    SNACK("분식"),
    CAFE_BAKERY("카페·베이커리"),
    CHICKEN_PUB("치킨·호프"),
    BBQ("고기구이"),
    BUFFET("뷔페"),
    CATERING("단체급식");

    private final String displayName;
}
