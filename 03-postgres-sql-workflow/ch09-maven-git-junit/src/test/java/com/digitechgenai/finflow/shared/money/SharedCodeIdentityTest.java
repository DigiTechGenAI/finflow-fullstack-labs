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
 * Chapters 12 to 20 use these files unchanged (AccountClosedException from Chapter 16 on). This test fails if this chapter's copy drifts from
 * them. The hashes are SHA-256 of the file with Windows line endings turned into Unix ones, so a
 * checkout with either line ending passes.
 */
class SharedCodeIdentityTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "shared/money/Money.java,                 a63a824b7c4fbce9be05b47615f863a900238476857ae2c89f90661ac38b4e37",
            "shared/money/InvalidMoneyException.java, 8c8c1dcc9f228e2d7eb329f4875cc8d49d66f6b20fe3fce53a5b2306e497ce0f",
            "account/domain/AccountStatus.java,       bdc6e629c7e8516f2b2922d6fbedcf9286cd8bb803fd7682209b32a9b4cf849c",
            // Chapter 6: the exception hierarchy and ledger types of Chapters 12 to 20
            "shared/error/BusinessRuleViolationException.java,     91f6050d69c33b981b64dce42d8920a2a9a31b45ece2a1f04c261f2c24beeef6",
            "shared/error/ResourceNotFoundException.java,          b35f4ad413af4ffea3d4de06a12435865688a92a6b93b4cb1aebdf955b76e3db",
            "account/domain/InsufficientFundsException.java,       1fcda2fd17b3c4b4c875065a0c53229bf42229be6fb08053cf1ec5a2f2e2e2f7",
            "account/domain/AccountNotActiveException.java,        281f8ac58ee997b532b9cfcf477e8936848faecb138f76357c01dce6f2964121",
            "account/domain/CurrencyMismatchException.java,        63252c1525c404ff846c0755d9a3e057b5b64729b7e055adc587371456a61eca",
            "account/domain/AccountClosedException.java,           3f90e980eb70655468af97f7b9875867d162066a07c8edde82d92f91dae6725a",
            "account/domain/AccountNotFoundException.java,         951b1544d67dcec824d8b317f3077a6c7897ab8af1f34b3614152e32c93fb1f0",
            "transfer/domain/SameAccountTransferException.java,    d47dc2eb17fcf7c4cfb9be16e0014afeb9b9f965e3d5406eec76fe52148ef2dd",
            "ledger/domain/EntryDirection.java,                    352b43b8e12bb107b612a67d83c6749f3219bb0b984079d6772a473e53a5463f",
            "ledger/application/InvalidHistoryCursorException.java, fe34b96d8485695fc1f3af09e55487ab8ec6276ab1e7b4fedbdfc7b7050df925",
    })
    void isTheSameFileThatChapters12To20Use(String file, String expectedSha256) throws Exception {
        Path path = Path.of(System.getProperty("finflow.main.dir", "src/main/java"), "com/digitechgenai/finflow", file);
        String text = Files.readString(path, StandardCharsets.UTF_8).replace("\r\n", "\n");
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        assertThat(HexFormat.of().formatHex(hash)).isEqualTo(expectedSha256);
    }
}
