package com.digitechgenai.finflow.starter;

import com.digitechgenai.finflow.account.importer.OpeningBalanceImport;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** STARTER: written in the IDE, whose working directory was the repository root. */
class SampleDataTest {

    @Test
    void theSampleFileHasThreeAccounts() throws Exception {
        assertThat(OpeningBalanceImport.load(Path.of("ch09/data/opening-balances.csv"))).hasSize(3);
    }
}
