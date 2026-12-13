package com.dalai.llama.preprod.invitation.dto;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.constraints.Pattern;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** A language code such as en, hi, gu, mr, pa. */
@Pattern(regexp = "^(en|hi|gu|mr|pa|bn|ta|te|ml|kn|ur)$", message = "must be one of en, hi, gu, mr, pa, bn, ta, te, ml, kn, ur")
@Constraint(validatedBy = {})
@Target({ElementType.TYPE_USE, ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface LanguageCode {
    String message() default "must be a supported language code";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
