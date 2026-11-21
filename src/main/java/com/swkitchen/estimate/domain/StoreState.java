package com.swkitchen.estimate.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 가게 상태 */
@Getter
@RequiredArgsConstructor
public enum StoreState {

    NEW("신규 창업"),
    OPERATING("리모델링");

    private final String displayName;
}
