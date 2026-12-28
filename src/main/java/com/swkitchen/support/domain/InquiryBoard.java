package com.swkitchen.support.domain;

import java.util.List;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 고객이 보는 문의 게시판 */
@Getter
@RequiredArgsConstructor
public enum InquiryBoard {
    PERSONAL(List.of(InquiryKind.GENERAL, InquiryKind.AS)),
    CUSTOM(List.of(InquiryKind.CUSTOM));

    private final List<InquiryKind> kinds;
}
