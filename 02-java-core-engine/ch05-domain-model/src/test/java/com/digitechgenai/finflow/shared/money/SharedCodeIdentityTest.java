package com.digitechgenai.finflow.shared.money;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Chapters 12 to 20 use these three files unchanged. This test fails if this chapter's copy drifts from
 * them. The hashes are SHA-256 of the file with Windows line endings turned into Unix ones, so a
 * checkout with either line ending passes.
 */
class SharedCodeIdentityTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "shared/money/Money.java,                 a63a824b7c4fbce9be05b47615f863a900238476857ae2c89f90661ac38b4e37",
            "shared/money/InvalidMoneyException.java, 8c8c1dcc9f228e2d7eb329f4875cc8d49d66f6b20fe3fce53a5b2306e497ce0f",
            "account/domain/AccountStatus.java,       bdc6e629c7e8516f2b2922d6fbedcf9286cd8bb803fd7682209b32a9b4cf849c",
    })
    void isTheSameFileThatChapters12To20Use(String file, String expectedSha256) throws Exception {
        Path path = Path.of(System.getProperty("finflow.main.dir", "src/main/java"), "com/digitechgenai/finflow", file);
        String text = Files.readString(path, StandardCharsets.UTF_8).replace("\r\n", "\n");
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        assertThat(HexFormat.of().formatHex(hash)).isEqualTo(expectedSha256);
    }
}
