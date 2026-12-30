package com.digitechgenai.finflow.bff;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Chapter 17 side lab: a Backend-for-Frontend for FinFlow (section 17.3.4, the taught alternative).
 *
 * <p>The browser signs in through this server and receives only a session cookie. The tokens stay
 * here, and every call to {@code /api/**} is passed on to the FinFlow API with the user's access token.
 * Educational simulation: no production hardening (HTTPS, shared session store, rate limits).
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class BffApplication {

    public static void main(String[] args) {
        SpringApplication.run(BffApplication.class, args);
    }
}
