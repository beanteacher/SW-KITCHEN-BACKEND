package com.swkitchen.support.service;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** disputeKeywords 는 탈퇴할 때 분쟁 기록으로 남길 문의를 고르는 낱말이다. 바꾸면 그 뒤의 탈퇴부터 적용된다 */
@ConfigurationProperties("support")
public record SupportProperties(List<String> disputeKeywords) {
}
