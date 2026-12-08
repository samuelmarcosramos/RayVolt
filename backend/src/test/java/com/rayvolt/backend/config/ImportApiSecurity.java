package com.rayvolt.backend.config;

import org.springframework.context.annotation.Import;
import java.lang.annotation.*;

/** Applies the application's security rules in a @WebMvcTest slice instead of Spring Boot's defaults. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import({SecurityConfig.class, JwtConfig.class, ClockConfig.class})
public @interface ImportApiSecurity { }
