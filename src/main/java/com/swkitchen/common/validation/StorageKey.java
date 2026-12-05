package com.swkitchen.common.validation;

import com.swkitchen.common.storage.AttachmentType;
import com.swkitchen.common.storage.EstimateFileStorage;
import com.swkitchen.common.storage.ImageStorage;
import com.swkitchen.common.storage.ImageType;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Arrays;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 먼저 올려 받은 파일 키가 그 저장소가 만드는 모양({폴더}{UUID}.{확장자})인지 본다.
 * 폴더·확장자는 키를 만드는 저장소·형식 enum 에서 읽어, 형식이 늘면 검사도 함께 바뀐다. 비어 있으면 통과(@NotNull 로 따로 본다)
 */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = StorageKey.Validator.class)
public @interface StorageKey {

    String IMAGE_MESSAGE = "이미지 키 형식이 맞지 않습니다.";
    String ATTACHMENT_MESSAGE = "첨부 파일 키 형식이 맞지 않습니다.";

    Kind value();

    // 비우면 Kind 의 문구를 쓴다
    String message() default "";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    enum Kind {
        PRODUCT_IMAGE(ImageStorage.FOLDER, extensions(ImageType.values(), ImageType::getExtension), IMAGE_MESSAGE),
        ESTIMATE_FILE(EstimateFileStorage.FOLDER, extensions(AttachmentType.values(), AttachmentType::getExtension), ATTACHMENT_MESSAGE);

        private final Pattern pattern;
        private final String message;

        Kind(String folder, String extensions, String message) {
            this.pattern = Pattern.compile("^" + Pattern.quote(folder) + "[0-9a-f-]{36}\\.(" + extensions + ")$");
            this.message = message;
        }

        private static <T> String extensions(T[] types, Function<T, String> extension) {
            return Arrays.stream(types).map(extension).collect(Collectors.joining("|"));
        }
    }

    class Validator implements ConstraintValidator<StorageKey, String> {

        private Kind kind;
        private String message;

        @Override
        public void initialize(StorageKey annotation) {
            kind = annotation.value();
            message = annotation.message().isEmpty() ? kind.message : annotation.message();
        }

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null || kind.pattern.matcher(value).matches()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(message).addConstraintViolation();
            return false;
        }
    }
}
