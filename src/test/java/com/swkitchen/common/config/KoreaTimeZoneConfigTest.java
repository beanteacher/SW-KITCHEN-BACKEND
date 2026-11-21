package com.swkitchen.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

class KoreaTimeZoneConfigTest {

    record Body(LocalDateTime at) {
    }

    ObjectMapper mapper = mapper();

    @Test
    @DisplayName("내보낼 때 시각은 그대로 두고 +09:00 을 붙인다")
    void write() throws Exception {
        assertThat(mapper.writeValueAsString(new Body(LocalDateTime.of(2026, 11, 24, 18, 0, 0, 123_456_000))))
            .isEqualTo("{\"at\":\"2026-11-24T18:00:00.123456+09:00\"}");
    }

    @Test
    @DisplayName("받을 때 시간대가 붙어 있으면 한국 시각으로 옮기고, 없으면 한국 시각으로 본다")
    void read() throws Exception {
        LocalDateTime expected = LocalDateTime.of(2026, 11, 24, 18, 0);

        assertThat(mapper.readValue("{\"at\":\"2026-11-24T18:00:00+09:00\"}", Body.class).at()).isEqualTo(expected);
        assertThat(mapper.readValue("{\"at\":\"2026-11-24T09:00:00Z\"}", Body.class).at()).isEqualTo(expected);
        assertThat(mapper.readValue("{\"at\":\"2026-11-24T18:00:00\"}", Body.class).at()).isEqualTo(expected);
    }

    private static ObjectMapper mapper() {
        Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
        new KoreaTimeZoneConfig().addKoreaOffsetToLocalDateTime().customize(builder);
        return builder.build();
    }
}
