package com.digitechgenai.finflow.account.importer;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.shared.money.InvalidMoneyException;
import com.digitechgenai.finflow.shared.money.Money;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpeningBalanceImportTest {

    private static final String HEADER = "account_id,account_number,currency,opening_balance\n";
    private static final String ASHA = "a0000000-0000-0000-0000-000000000001,FF00ASHA0001,USD,100.00\n";

    @TempDir
    Path folder;

    @Test
    void loadsTheLabsSampleFile() throws Exception {
        List<Account> accounts = OpeningBalanceImport.load(Path.of("data/opening-balances.csv"));
        assertThat(accounts).extracting(Account::accountNumber)
                .containsExactly("FF00ASHA0001", "FF00ASHA0002", "FF00BEN00001");
        assertThat(accounts.get(1).balance()).isEqualTo(Money.of("50.00", "EUR"));
    }

    @Test
    void skipsBlankLinesAndAcceptsWindowsLineEndings() throws Exception {
        String text = (HEADER + ASHA + "\n").replace("\n", "\r\n");
        assertThat(OpeningBalanceImport.read(new StringReader(text))).hasSize(1);
    }

    @Test
    void namesTheLineAndKeepsTheCauseOfABadAmount() {
        String text = HEADER + ASHA + "b0000000-0000-0000-0000-000000000001,FF00BEN00001,USD,1,250.00\n";
        assertThatThrownBy(() -> OpeningBalanceImport.read(new StringReader(text)))
                .isInstanceOf(OpeningBalanceImportException.class)
                .hasMessage("Line 3: expected 4 fields, found 5");

        String badAmount = HEADER + "b0000000-0000-0000-0000-000000000001,FF00BEN00001,USD,12.345\n";
        assertThatThrownBy(() -> OpeningBalanceImport.read(new StringReader(badAmount)))
                .isInstanceOf(OpeningBalanceImportException.class)
                .hasMessage("Line 2: Amount 12.345 has more than 2 decimal places for USD")
                .hasCauseInstanceOf(InvalidMoneyException.class);
    }

    @Test
    void rejectsAWrongHeaderAndDuplicateAccounts() {
        assertThatThrownBy(() -> OpeningBalanceImport.read(new StringReader("id,number,currency,amount\n")))
                .isInstanceOf(OpeningBalanceImportException.class)
                .hasMessageStartingWith("Line 1: expected the header");
        assertThatThrownBy(() -> OpeningBalanceImport.read(new StringReader(HEADER + ASHA + ASHA)))
                .isInstanceOf(OpeningBalanceImportException.class)
                .hasMessage("Duplicate identifier: a0000000-0000-0000-0000-000000000001");
    }

    @Test
    void aMissingFileIsReportedWithItsNameAndTheOriginalCause() {
        assertThatThrownBy(() -> OpeningBalanceImport.load(folder.resolve("missing.csv")))
                .isInstanceOf(OpeningBalanceImportException.class)
                .hasMessage("Could not read missing.csv")
                .hasCauseInstanceOf(NoSuchFileException.class);
    }

    @Test
    void closesTheFileItOpened() throws Exception {
        Path file = folder.resolve("balances.csv");
        Files.writeString(file, HEADER + ASHA, StandardCharsets.UTF_8);
        OpeningBalanceImport.load(file);
        // On Windows an open file cannot be deleted; try-with-resources must have closed it.
        Files.delete(file);
        assertThat(file).doesNotExist();
    }

    @Test
    void theCheckedExceptionIsPartOfTheSignature() throws NoSuchMethodException {
        assertThat(OpeningBalanceImport.class.getMethod("load", Path.class).getExceptionTypes())
                .containsExactly(OpeningBalanceImportException.class);
        assertThat(OpeningBalanceImport.class.getMethod("read", java.io.Reader.class).getExceptionTypes())
                .containsExactlyInAnyOrder(IOException.class, OpeningBalanceImportException.class);
    }
}
