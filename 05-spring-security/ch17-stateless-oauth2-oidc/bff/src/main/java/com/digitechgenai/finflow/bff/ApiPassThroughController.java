package com.digitechgenai.finflow.bff;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.web.client.OAuth2ClientHttpRequestInterceptor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

/**
 * Passes the browser's {@code /api/**} calls on to the FinFlow API, adding the signed-in user's access
 * token. Only listed headers cross in either direction: the session cookie never reaches the API, and
 * the token never reaches the browser.
 */
@RestController
class ApiPassThroughController {

    private static final List<String> REQUEST_HEADERS = List.of(
            HttpHeaders.CONTENT_TYPE, HttpHeaders.ACCEPT, "Idempotency-Key", "traceparent");
    private static final List<String> RESPONSE_HEADERS = List.of(
            HttpHeaders.CONTENT_TYPE, HttpHeaders.LOCATION, HttpHeaders.RETRY_AFTER, "Idempotent-Replayed");

    private final RestClient api;
    private final String apiBaseUrl;

    ApiPassThroughController(RestClient.Builder builder, OAuth2AuthorizedClientManager authorizedClients,
            BffProperties properties) {
        OAuth2ClientHttpRequestInterceptor bearer = new OAuth2ClientHttpRequestInterceptor(authorizedClients);
        bearer.setClientRegistrationIdResolver(request -> "keycloak");   // one identity provider
        this.apiBaseUrl = properties.apiBaseUrl().toString().replaceAll("/+$", "");
        this.api = builder.baseUrl(properties.apiBaseUrl().toString())
                .requestInterceptor(bearer)
                .build();
    }

    /**
     * The API builds absolute URLs from its own address (Location: http://api-host/api/v1/transfers/...).
     * The browser must never see that address, and must come back through the BFF: keep the path only.
     * Found in the Chapter 17 hand check, not by the first version of the tests.
     */
    private String toBrowserView(String headerValue) {
        return headerValue.startsWith(apiBaseUrl + "/") ? headerValue.substring(apiBaseUrl.length()) : headerValue;
    }

    @RequestMapping(path = "/api/**", method = { RequestMethod.GET, RequestMethod.POST })
    ResponseEntity<byte[]> passThrough(HttpServletRequest request, @RequestBody(required = false) byte[] body) {
        String query = request.getQueryString();
        String path = request.getRequestURI() + (query == null ? "" : "?" + query);

        RestClient.RequestBodySpec call = api.method(HttpMethod.valueOf(request.getMethod()))
                .uri(path)
                .headers(headers -> REQUEST_HEADERS.forEach(name -> {
                    String value = request.getHeader(name);
                    if (value != null) {
                        headers.set(name, value);
                    }
                }));
        if (body != null) {
            call.body(body);
        }
        // exchange(): the API's 4xx and 5xx answers go back to the browser unchanged, Problem Details included.
        return call.exchange((apiRequest, apiResponse) -> {
            HttpHeaders headers = new HttpHeaders();
            RESPONSE_HEADERS.forEach(name -> {
                List<String> values = apiResponse.getHeaders().get(name);
                if (values != null) {
                    headers.put(name, values.stream().map(this::toBrowserView).toList());
                }
            });
            return ResponseEntity.status(apiResponse.getStatusCode())
                    .headers(headers)
                    .body(apiResponse.getBody().readAllBytes());
        });
    }
}
