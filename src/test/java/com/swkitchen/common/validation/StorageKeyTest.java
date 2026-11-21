package com.swkitchen.common.validation;

import static com.swkitchen.common.validation.StorageKey.Kind.ESTIMATE_FILE;
import static com.swkitchen.common.validation.StorageKey.Kind.PRODUCT_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class StorageKeyTest {

    static final String UUID = "5c1e0d2a-3b4f-4c5d-8e6f-7a8b9c0d1e2f";

    record Image(@StorageKey(PRODUCT_IMAGE) String key) {
    }

    record Attachment(@StorageKey(ESTIMATE_FILE) String key) {
    }

    Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    @DisplayName("저장소가 만드는 모양({폴더}{UUID}.{확장자})이면 통과하고, 비어 있으면 따로 보지 않는다")
    void valid() {
        assertThat(validator.validate(new Image("products/" + UUID + ".webp"))).isEmpty();
        assertThat(validator.validate(new Attachment("estimates/" + UUID + ".pdf"))).isEmpty();
        assertThat(validator.validate(new Attachment(null))).isEmpty();
    }

    @Test
    @DisplayName("다른 폴더, 그 저장소가 받지 않는 확장자, 다른 모양이면 그 종류의 문구로 막는다")
    void invalid() {
        assertThat(messages(validator.validate(new Image("products/" + UUID + ".pdf")))).containsExactly(StorageKey.IMAGE_MESSAGE);
        assertThat(messages(validator.validate(new Image("estimates/" + UUID + ".jpg")))).containsExactly(StorageKey.IMAGE_MESSAGE);
        assertThat(messages(validator.validate(new Attachment("estimates/../" + UUID + ".pdf")))).containsExactly(StorageKey.ATTACHMENT_MESSAGE);
    }

    private static <T> List<String> messages(Set<ConstraintViolation<T>> violations) {
        return violations.stream().map(ConstraintViolation::getMessage).toList();
    }
}
