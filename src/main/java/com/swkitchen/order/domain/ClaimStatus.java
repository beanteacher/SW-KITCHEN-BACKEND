package com.swkitchen.order.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ClaimStatus {

    REQUESTED("신청"),
    APPROVED("승인"),
    REJECTED("거절");

    private final String displayName;
}
