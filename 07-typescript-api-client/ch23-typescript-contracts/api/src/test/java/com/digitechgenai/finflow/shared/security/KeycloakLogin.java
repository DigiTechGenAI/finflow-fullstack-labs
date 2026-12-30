package com.digitechgenai.finflow.shared.security;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import tools.jackson.databind.json.JsonMapper;

/**
 * Signs a user in to Keycloak the way a browser app does: Authorization Code flow with PKCE.
 * It fetches the login page, submits the form, catches the redirect with the code, and exchanges
 * the code (plus the PKCE verifier) for tokens. No password grant: that grant is disabled in the
 * realm, as the OAuth 2.0 Security Best Current Practice (RFC 9700) requires.
 *
 * <p>Test code only. It depends on the shape of Keycloak's login page (form id "kc-form-login").
 */
public final class KeycloakLogin {

    private static final Pattern LOGIN_FORM = Pattern.compile("<form id=\"kc-form-login\"[^>]*action=\"([^\"]+)\"");

    private KeycloakLogin() {
    }

    public static String accessToken(URI realm, String clientId, String redirectUri, String username, String password) {
        HttpClient http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)        // the final redirect carries the code
                .build();
        String verifier = randomUrlSafe(32);
        String challenge = base64Url(sha256(verifier));
        try {
            URI authorize = URI.create(realm + "/protocol/openid-connect/auth?" + form(Map.of(
                    "client_id", clientId, "response_type", "code", "scope", "openid",
                    "redirect_uri", redirectUri, "state", randomUrlSafe(16),
                    "code_challenge", challenge, "code_challenge_method", "S256")));
            HttpResponse<String> loginPage = http.send(HttpRequest.newBuilder(authorize).build(),
                    HttpResponse.BodyHandlers.ofString());
            // Keycloak marks its login-session cookies Secure, even on http://localhost. Browsers and curl
            // send Secure cookies to localhost; java.net.CookieManager does not, and Keycloak then
            // answers the form with 400. So the cookies are passed on by hand.
            String cookies = loginPage.headers().allValues("Set-Cookie").stream()
                    .map(cookie -> cookie.substring(0, cookie.indexOf(';')))
                    .collect(Collectors.joining("; "));
            Matcher action = LOGIN_FORM.matcher(loginPage.body());
            if (!action.find()) {
                throw new IllegalStateException("No Keycloak login form in the response");
            }

            HttpRequest submit = HttpRequest.newBuilder(URI.create(action.group(1).replace("&amp;", "&")))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Cookie", cookies)
                    .POST(HttpRequest.BodyPublishers.ofString(form(Map.of("username", username, "password", password))))
                    .build();
            HttpResponse<String> afterLogin = http.send(submit, HttpResponse.BodyHandlers.ofString());
            String location = afterLogin.headers().firstValue("Location")
                    .orElseThrow(() -> new IllegalStateException("Login failed: HTTP " + afterLogin.statusCode()));
            String code = queryParameter(URI.create(location), "code");

            HttpResponse<String> tokens = http.send(post(URI.create(realm + "/protocol/openid-connect/token"),
                    Map.of("grant_type", "authorization_code", "client_id", clientId, "code", code,
                            "redirect_uri", redirectUri, "code_verifier", verifier)),
                    HttpResponse.BodyHandlers.ofString());
            return JsonMapper.builder().build().readTree(tokens.body()).get("access_token").asString();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    private static HttpRequest post(URI uri, Map<String, String> fields) {
        return HttpRequest.newBuilder(uri)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(fields)))
                .build();
    }

    private static String form(Map<String, String> fields) {
        return fields.entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    private static String queryParameter(URI uri, String name) {
        for (String pair : uri.getRawQuery().split("&")) {
            String[] parts = pair.split("=", 2);
            if (parts[0].equals(name) && parts.length == 2) {
                return URLDecoder.decode(parts[1], StandardCharsets.UTF_8);
            }
        }
        throw new IllegalStateException("No '" + name + "' in " + uri);
    }

    private static String randomUrlSafe(int bytes) {
        byte[] random = new byte[bytes];
        new SecureRandom().nextBytes(random);
        return base64Url(random);
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
