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
@Constraint(validatedBy = {ValidEstimateRequest.CreateValidator.class, ValidEstimateRequest.UpdateValidator.class})
@interface ValidEstimateRequest {

    String message() default "";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class CreateValidator implements ConstraintValidator<ValidEstimateRequest, EstimateDto.CreateRequest> {

        @Override
        public boolean isValid(EstimateDto.CreateRequest request, ConstraintValidatorContext context) {
            return DemolitionRule.isValid(request.storeState(), request.needsDemolition(), context);
        }
    }

    class UpdateValidator implements ConstraintValidator<ValidEstimateRequest, EstimateDto.UpdateRequest> {

        @Override
        public boolean isValid(EstimateDto.UpdateRequest request, ConstraintValidatorContext context) {
            return DemolitionRule.isValid(request.storeState(), request.needsDemolition(), context);
        }
    }

    // 요청·요청서 수정이 같은 검사를 쓴다
    final class DemolitionRule {

        static boolean isValid(StoreState storeState, Boolean needsDemolition, ConstraintValidatorContext context) {
            if (needsDemolition == null || storeState == StoreState.OPERATING) {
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
