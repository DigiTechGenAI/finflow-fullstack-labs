package com.digitechgenai.finflow.account.importer;

/**
 * The opening-balance file could not be read or contains a line that is not valid. Checked: whoever
 * starts an import must decide what to do with a bad file, and the compiler makes sure they do.
 */
public class OpeningBalanceImportException extends Exception {

    public OpeningBalanceImportException(String message, Throwable cause) {
        super(message, cause);
    }
}
