package com.swkitchen.estimate.dto;

import com.swkitchen.estimate.domain.StoreState;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 견적 요청에서 여러 칸을 함께 봐야 하는 검사. 철거 여부는 리모델링일 때만 받는다 (화면은 신규 창업이면 칸을 숨긴다) */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidEstimateRequest.Validator.class)
@interface ValidEstimateRequest {

    String message() default "";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidEstimateRequest, EstimateDto.CreateRequest> {

        @Override
        public boolean isValid(EstimateDto.CreateRequest request, ConstraintValidatorContext context) {
            if (request.needsDemolition() == null || request.storeState() == StoreState.OPERATING) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate("철거 여부는 리모델링일 때만 고릅니다.")
                .addPropertyNode("needsDemolition")
                .addConstraintViolation();
            return false;
        }
    }
}
