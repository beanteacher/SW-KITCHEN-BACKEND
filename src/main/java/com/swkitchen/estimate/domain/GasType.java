package com.swkitchen.estimate.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 가스 종류 */
@Getter
@RequiredArgsConstructor
public enum GasType {

    LNG("LNG"),
    LPG("LPG"),
    UNKNOWN("미확인");

    private final String displayName;
}
