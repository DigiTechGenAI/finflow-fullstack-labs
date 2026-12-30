package com.digitechgenai.finflow.shared.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * For @WebMvcTest slices: the application's real security rules and token validation, with
 * tokens signed by TestTokens. A slice does not scan @Configuration classes, so they are imported.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import({ SecurityConfiguration.class, ProblemDetailsSecurityHandlers.class })
@ActiveProfiles("test")
public @interface WebSliceSecurity {
}
