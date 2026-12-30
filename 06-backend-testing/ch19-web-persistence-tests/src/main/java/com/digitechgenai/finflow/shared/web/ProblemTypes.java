package com.digitechgenai.finflow.shared.web;

import java.net.URI;

/**
 * Problem type URIs (RFC 9457 "type" member).
 *
 * <p>FinFlow uses the reserved example domain. A real API should point these at
 * published documentation pages describing each problem and how to resolve it.
 */
public final class ProblemTypes {

    private static final String BASE = "https://finflow.example/problems/";

    private ProblemTypes() {
    }

    public static URI of(String code) {
        return URI.create(BASE + code);
    }
}
