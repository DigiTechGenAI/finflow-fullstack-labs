package com.digitechgenai.finflow.risk.client;

import java.net.http.HttpClient;
import java.time.Duration;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.retry.RetryListener;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.core.retry.Retryable;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
class RiskCheckClientConfiguration {

    /** One retry: the check is a read-only question, so asking twice is safe; asking five times is not useful. */
    static final long MAX_RETRIES = 1;
    static final Duration RETRY_DELAY = Duration.ofMillis(100);

    @Bean
    RestClient riskCheckRestClient(RestClient.Builder builder, RiskCheckProperties properties) {
        // The injected builder carries Spring Boot's observation support: every call gets a
        // client span, a traceparent header and an http.client.requests metric.
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withTimeouts(properties.connectTimeout(), properties.readTimeout());
        return builder
                .baseUrl(properties.baseUrl().toString())
                .requestFactory(ClientHttpRequestFactoryBuilder.jdk()
                        // The JDK client defaults to HTTP/2 and, on plain http, asks to upgrade (h2c).
                        // The simulator accepted the upgrade and then reset the stream; pin what we tested.
                        .withHttpClientCustomizer(client -> client.version(HttpClient.Version.HTTP_1_1))
                        .build(settings))
                .defaultHeader("X-Api-Key", properties.apiKey())
                .build();
    }

    @Bean
    RetryTemplate riskCheckRetryTemplate(MeterRegistry meterRegistry) {
        RetryPolicy policy = RetryPolicy.builder()
                .maxRetries(MAX_RETRIES)
                .delay(RETRY_DELAY)
                .predicate(RiskCheckClientConfiguration::isTransient)
                .build();
        RetryTemplate template = new RetryTemplate(policy);
        Counter retries = Counter.builder("finflow.risk.check.retries")
                .description("Risk-check calls repeated after a transient failure")
                .register(meterRegistry);
        template.setRetryListener(new RetryListener() {
            @Override
            public void beforeRetry(RetryPolicy retryPolicy, Retryable<?> retryable) {
                retries.increment();
            }
        });
        return template;
    }

    /** Timeouts, refused connections (ResourceAccessException) and 5xx answers may succeed next time; 4xx will not. */
    static boolean isTransient(Throwable failure) {
        return failure instanceof ResourceAccessException || failure instanceof HttpServerErrorException;
    }
}
