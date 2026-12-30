package com.digitechgenai.finflow.persistence;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

/** Checks on the migration files themselves. No database needed. */
class MigrationFilesTest {

    /** SHA-256 of Chapter 12's V1__core_schema.sql. The schema Chapter 12 maps with JPA is the one built here. */
    private static final String CHAPTER_12_V1_SHA256 = "64f3ff8de960c937607fab3bdb085091dd7aa78e0c256f2e1958cb7d944a6283";

    @Test
    void version1IsByteForByteTheMigrationChapter12Uses() throws Exception {
        assertThat(sha256("/db/migration/V1__core_schema.sql")).isEqualTo(CHAPTER_12_V1_SHA256);
    }

    @Test
    void demoDataIsKeptOutOfTheSchemaLocation() {
        assertThat(getClass().getResource("/db/migration/R__demo_data.sql")).isNull();
        assertThat(getClass().getResource("/db/seed/R__demo_data.sql")).isNotNull();
    }

    private String sha256(String resource) throws Exception {
        try (InputStream in = getClass().getResourceAsStream(resource)) {
            assertThat(in).as(resource).isNotNull();
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(in.readAllBytes()));
        }
    }
}
