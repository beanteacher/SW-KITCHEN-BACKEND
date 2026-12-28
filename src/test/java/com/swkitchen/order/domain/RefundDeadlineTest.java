package com.swkitchen.order.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("환불 기한")
class RefundDeadlineTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({
        "2026-12-21, 2026-12-24", // 월 → 목
        "2026-12-23, 2026-12-28", // 수 → 월
        "2026-12-25, 2026-12-30", // 금 → 수
        "2026-12-26, 2026-12-30", // 토 → 수
        "2026-12-27, 2026-12-30"  // 일 → 수
    })
    @DisplayName("다음 날부터 토·일요일을 빼고 3일을 센다")
    void from(LocalDate startOn, LocalDate dueOn) {
        assertThat(RefundDeadline.from(startOn)).isEqualTo(dueOn);
    }
}
