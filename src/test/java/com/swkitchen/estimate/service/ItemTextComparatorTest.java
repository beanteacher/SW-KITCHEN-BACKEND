package com.swkitchen.estimate.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ItemTextComparatorTest {

    @ParameterizedTest
    @DisplayName("품명과 규격에서 연속된 숫자는 크기순으로 비교하고 동률이면 원문으로 구분한다")
    @CsvSource({
        "1조 싱크대 900, 1조 싱크대 1000",
        "900 × 700, 1200 × 700",
        "가, 나",
        "09, 9",
        "9가, 09나",
        "09나, 9다",
        "9가, 9다",
        "000, 1",
        "99999999999999999999999999999, 100000000000000000000000000000",
        "'', 가",
        "1조 싱크대, 싱크대"
    })
    void compare(String first, String second) {
        ItemTextComparator comparator = new ItemTextComparator();
        assertThat(comparator.compare(first, second)).isNegative();
        assertThat(comparator.compare(second, first)).isPositive();
        assertThat(comparator.compare(first, first)).isZero();
    }
}
