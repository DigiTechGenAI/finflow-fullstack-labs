package com.digitechgenai.finflow.shared.security;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;

/**
 * Signs access tokens for tests, shaped like Keycloak's (realm roles under realm_access.roles).
 *
 * <p>The key pair is generated when the test JVM starts and is never written to disk. The public
 * half is published as a JWK Set on a local HTTP server, exactly as Keycloak publishes its keys,
 * and TestTokensContextCustomizerFactory points spring.security.oauth2.resourceserver.jwt.jwk-set-uri at it. The
 * application therefore validates these tokens through the same code path, with the same issuer,
 * audience and expiry rules, as Keycloak's.
 */
public final class TestTokens {

    public static final String ISSUER = "https://idp.finflow.test/realms/finflow";
    public static final String AUDIENCE = "finflow-api";

    private static final KeyPair KEYS = rsaKeyPair();
    /** A second key pair the application does not trust: a forged token. */
    private static final KeyPair STRANGER_KEYS = rsaKeyPair();
    private static HttpServer jwksServer;

    private TestTokens() {
    }

    /** "Bearer ..." for a valid token with the given subject and realm roles. */
    public static String bearer(String subject, String... roles) {
        return "Bearer " + token().subject(subject).roles(roles).compact();
    }

    public static Builder token() {
        return new Builder();
    }

    /** The JWK Set URI of the trusted key, served from 127.0.0.1 for the lifetime of the test JVM. */
    static synchronized URI jwkSetUri() {
        if (jwksServer == null) {
            byte[] jwks = new JWKSet(new RSAKey.Builder((RSAPublicKey) KEYS.getPublic()).keyID("test-key").build())
                    .toString().getBytes(StandardCharsets.UTF_8);   // public keys only
            try {
                HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
                server.createContext("/certs", exchange -> {
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, jwks.length);
                    try (OutputStream body = exchange.getResponseBody()) {
                        body.write(jwks);
                    }
                });
                server.start();
                jwksServer = server;
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }
        return URI.create("http://127.0.0.1:" + jwksServer.getAddress().getPort() + "/certs");
    }

    private static KeyPair rsaKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static final class Builder {

        private String subject = "00000000-0000-4000-8000-000000000000";
        private List<String> roles = List.of();
        private List<String> audience = List.of(AUDIENCE);
        private String issuer = ISSUER;
        private Instant expiresAt = Instant.now().plus(Duration.ofMinutes(5));
        private KeyPair signingKeys = KEYS;
        private boolean unsigned;
        private boolean rolesAtTopLevel;
        private List<String> groups = List.of();

        public Builder subject(String subject) {
            this.subject = subject;
            return this;
        }

        public Builder roles(String... roles) {
            this.roles = List.of(roles);
            return this;
        }

        public Builder audience(String... audience) {
            this.audience = List.of(audience);
            return this;
        }

        public Builder issuer(String issuer) {
            this.issuer = issuer;
            return this;
        }

        public Builder expiresAt(Instant expiresAt) {
            this.expiresAt = expiresAt;
            return this;
        }

        /** Keycloak group paths, as the "branch groups" mapper writes them: "/branches/BR-EAST". */
        public Builder groups(String... groups) {
            this.groups = List.of(groups);
            return this;
        }

        /** Roles in a top-level "roles" claim instead of Keycloak's realm_access.roles. */
        public Builder rolesAtTopLevel() {
            this.rolesAtTopLevel = true;
            return this;
        }

        public Builder signedByStranger() {
            this.signingKeys = STRANGER_KEYS;
            return this;
        }

        /** {"alg":"none"}: the classic attack on JWT libraries that trust the header. */
        public Builder unsigned() {
            this.unsigned = true;
            return this;
        }

        public String compact() {
            JWTClaimsSet.Builder builder = new JWTClaimsSet.Builder()
                    .issuer(issuer)
                    .subject(subject)
                    .audience(audience)
                    .issueTime(Date.from(expiresAt.minus(Duration.ofMinutes(5))))
                    .expirationTime(Date.from(expiresAt))
                    .claim("azp", "finflow-web")
                    .claim(rolesAtTopLevel ? "roles" : "realm_access",
                            rolesAtTopLevel ? roles : Map.of("roles", roles));
            if (!groups.isEmpty()) {
                builder.claim("groups", groups);
            }
            JWTClaimsSet claims = builder.build();
            if (unsigned) {
                return new PlainJWT(claims).serialize();
            }
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256).type(JOSEObjectType.JWT).keyID("test-key").build(),
                    claims);
            try {
                jwt.sign(new RSASSASigner((RSAPrivateKey) signingKeys.getPrivate()));
            } catch (JOSEException ex) {
                throw new IllegalStateException(ex);
            }
            return jwt.serialize();
        }
    }
}
