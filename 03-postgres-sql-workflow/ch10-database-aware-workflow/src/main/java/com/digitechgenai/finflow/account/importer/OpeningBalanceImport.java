package com.digitechgenai.finflow.account.importer;

import com.digitechgenai.finflow.account.domain.Account;
import com.digitechgenai.finflow.account.domain.AccountId;
import com.digitechgenai.finflow.shared.collect.Identified;
import com.digitechgenai.finflow.shared.money.Money;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads opening balances from CSV text:
 * <pre>
 * account_id,account_number,currency,opening_balance
 * a0000000-0000-0000-0000-000000000001,FF00ASHA0001,USD,100.00
 * </pre>
 * The import stops at the first bad line (exercise (b) changes that).
 */
public final class OpeningBalanceImport {

    static final String HEADER = "account_id,account_number,currency,opening_balance";

    private OpeningBalanceImport() {
    }

    public static List<Account> load(Path file) throws OpeningBalanceImportException {
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return read(reader);
        } catch (IOException ex) {
            throw new OpeningBalanceImportException("Could not read " + file.getFileName(), ex);
        }
    }

    /** Reads every line; the caller closes the reader. */
    public static List<Account> read(Reader source) throws IOException, OpeningBalanceImportException {
        BufferedReader reader = source instanceof BufferedReader buffered ? buffered : new BufferedReader(source);
        String header = reader.readLine();
        if (!HEADER.equals(header)) {
            throw new OpeningBalanceImportException("Line 1: expected the header " + HEADER, null);
        }
        List<Account> accounts = new ArrayList<>();
        int lineNumber = 1;
        String line;
        while ((line = reader.readLine()) != null) {
            lineNumber++;
            if (line.isEmpty()) {
                continue;
            }
            accounts.add(parse(line, lineNumber));
        }
        try {
            Identified.indexById(accounts);
        } catch (IllegalArgumentException duplicate) {
            throw new OpeningBalanceImportException(duplicate.getMessage(), duplicate);
        }
        return accounts;
    }

    private static Account parse(String line, int lineNumber) throws OpeningBalanceImportException {
        String[] fields = line.split(",", -1);
        if (fields.length != 4) {
            throw new OpeningBalanceImportException(
                    "Line " + lineNumber + ": expected 4 fields, found " + fields.length, null);
        }
        try {
            return new Account(AccountId.parse(fields[0]), fields[1], Money.of(fields[3], fields[2]));
        } catch (IllegalArgumentException invalid) {
            // InvalidMoneyException and AccountId.parse's errors are IllegalArgumentExceptions.
            throw new OpeningBalanceImportException("Line " + lineNumber + ": " + invalid.getMessage(), invalid);
        }
    }
}
