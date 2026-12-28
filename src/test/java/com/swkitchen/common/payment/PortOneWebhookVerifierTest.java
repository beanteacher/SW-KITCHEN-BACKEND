package com.swkitchen.common.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.swkitchen.common.identity.PortOneProperties;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PortOneWebhookVerifierTest {

    // Standard Webhooks 규격 문서의 예시 값 (키·id·시각·본문·서명)
    static final String SECRET = "whsec_MfKQ9r8GKYqrTwjUPD8ILPZIo2LaLaSw";
    static final String ID = "msg_p5jXN8AQM9LWM0D4loKWxJek";
    static final String TIMESTAMP = "1614265330";
    static final String BODY = "{\"test\": 2432232314}";
    static final String SIGNATURE = "v1,g0hM9SsE+OTPJTGt/tmIKtSyZlE3uFJELVlNIOLJ1OE=";
    static final Instant SENT_AT = Instant.ofEpochSecond(1614265330);

    final PortOneWebhookVerifier verifier = new PortOneWebhookVerifier(new PortOneProperties("", false, SECRET));

    @Test
    @DisplayName("규격 예시의 서명이 맞는다고 본다. 서명이 여러 개 와도 하나만 맞으면 된다")
    void standardExample() {
        assertThat(verifier.verify(ID, TIMESTAMP, SIGNATURE, BODY, SENT_AT)).isTrue();
        assertThat(verifier.verify(ID, TIMESTAMP, "v1,AAAA " + SIGNATURE, BODY, SENT_AT)).isTrue();
    }

    @Test
    @DisplayName("본문·id 가 하나라도 바뀌면 거부한다")
    void tampered() {
        assertThat(verifier.verify(ID, TIMESTAMP, SIGNATURE, "{\"test\": 1}", SENT_AT)).isFalse();
        assertThat(verifier.verify("msg_other", TIMESTAMP, SIGNATURE, BODY, SENT_AT)).isFalse();
        assertThat(verifier.verify(ID, TIMESTAMP, "v1,not-base64!", BODY, SENT_AT)).isFalse();
    }

    @Test
    @DisplayName("보낸 시각에서 5분이 넘게 지났거나 앞서면 거부한다 (가로챈 웹훅을 나중에 다시 보내는 것을 막는다)")
    void tooOld() {
        assertThat(verifier.verify(ID, TIMESTAMP, SIGNATURE, BODY, SENT_AT.plusSeconds(300))).isTrue();
        assertThat(verifier.verify(ID, TIMESTAMP, SIGNATURE, BODY, SENT_AT.plusSeconds(301))).isFalse();
        assertThat(verifier.verify(ID, TIMESTAMP, SIGNATURE, BODY, SENT_AT.minusSeconds(301))).isFalse();
    }

    @Test
    @DisplayName("키가 비어 있거나 헤더가 빠지면 거부한다")
    void missing() {
        PortOneWebhookVerifier noSecret = new PortOneWebhookVerifier(new PortOneProperties("", false, ""));

        assertThat(noSecret.verify(ID, TIMESTAMP, SIGNATURE, BODY, SENT_AT)).isFalse();
        assertThat(verifier.verify(null, TIMESTAMP, SIGNATURE, BODY, SENT_AT)).isFalse();
        assertThat(verifier.verify(ID, "abc", SIGNATURE, BODY, SENT_AT)).isFalse();
        assertThat(verifier.verify(ID, TIMESTAMP, null, BODY, SENT_AT)).isFalse();
    }
}
