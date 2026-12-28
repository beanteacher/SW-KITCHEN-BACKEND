package com.swkitchen.common.payment;

import com.swkitchen.common.identity.PortOneProperties;
import com.swkitchen.common.security.CryptoUtil;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 포트원 결제 웹훅의 서명을 확인한다. 포트원은 공개 규격 Standard Webhooks 를 따른다:
 * 서명할 글 = "{webhook-id}.{webhook-timestamp}.{본문}", 키 = "whsec_" 뒤를 Base64 로 푼 값, HMAC-SHA256 을 Base64 로.
 * webhook-signature 헤더에는 "v1,{서명}" 이 빈칸으로 여러 개 올 수 있다 (키를 바꾸는 동안)
 */
@Component
@RequiredArgsConstructor
public class PortOneWebhookVerifier {

    // 이보다 오래된(또는 미래의) 요청은 거부해, 가로챈 웹훅을 나중에 다시 보내도 받지 않는다
    static final Duration TOLERANCE = Duration.ofMinutes(5);
    private static final String SECRET_PREFIX = "whsec_";
    private static final String VERSION = "v1,";

    private final PortOneProperties properties;

    public boolean verify(String webhookId, String timestamp, String signatureHeader, String body, Instant now) {
        String secret = properties.webhookSecret();
        if (isBlank(secret) || isBlank(webhookId) || isBlank(timestamp) || isBlank(signatureHeader) || body == null) {
            return false;
        }
        long seconds;
        try {
            seconds = Long.parseLong(timestamp);
        } catch (NumberFormatException e) {
            return false;
        }
        if (Duration.between(Instant.ofEpochSecond(seconds), now).abs().compareTo(TOLERANCE) > 0) {
            return false;
        }
        byte[] expected = sign(secret, webhookId + "." + timestamp + "." + body);
        for (String candidate : signatureHeader.split(" ")) {
            if (candidate.startsWith(VERSION) && matches(expected, candidate.substring(VERSION.length()))) {
                return true;
            }
        }
        return false;
    }

    private static boolean matches(byte[] expected, String encoded) {
        try {
            return CryptoUtil.constantTimeEquals(expected, Base64.getDecoder().decode(encoded));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] sign(String secret, String content) {
        String key = secret.startsWith(SECRET_PREFIX) ? secret.substring(SECRET_PREFIX.length()) : secret;
        try {
            return CryptoUtil.hmacSha256(Base64.getDecoder().decode(key), content);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("웹훅 서명 키 형식이 맞지 않습니다", e);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
