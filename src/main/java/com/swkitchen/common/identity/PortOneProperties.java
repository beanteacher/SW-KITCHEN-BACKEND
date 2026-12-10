package com.swkitchen.common.identity;

import org.springframework.boot.context.properties.ConfigurationProperties;

// fillSimulatorBlanks: KCP 테스트(시뮬레이터)는 휴대폰 번호·성별을 비워서 준다. 로컬에서만 켜서 테스트 값으로 채운다
@ConfigurationProperties("portone")
// webhookSecret: 결제 웹훅 서명 확인 키. 비어 있으면 웹훅을 모두 거부한다
public record PortOneProperties(String apiSecret, boolean fillSimulatorBlanks, String webhookSecret) {
}
