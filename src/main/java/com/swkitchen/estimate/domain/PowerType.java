package com.swkitchen.estimate.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 전기. 고객이 "미확인"을 고른 UNKNOWN 과 비워 둔 null 은 다르다 */
@Getter
@RequiredArgsConstructor
public enum PowerType {

    SINGLE("단상 220V"),
    THREE("삼상 380V"),
    UNKNOWN("미확인");

    private final String displayName;
}
