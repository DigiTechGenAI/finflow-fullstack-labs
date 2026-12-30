package com.digitechgenai.finflow.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ByteArrayResource;

/**
 * Learning test: what YAML does to money before Spring Boot ever sees it.
 */
class YamlMoneyLearningTest {

    private Object load(String yaml) throws Exception {
        var sources = new YamlPropertySourceLoader()
                .load("test", new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8)));
        return sources.get(0).getProperty("limit");
    }

    @Test
    void anUnquotedAmountIsParsedAsADouble() throws Exception {
        Object value = load("limit: 200000.00");

        assertThat(value).isInstanceOf(Double.class);
        assertThat(new BigDecimal(value.toString())).isEqualByComparingTo("200000.00")
                .hasScaleOf(1);
    }

    @Test
    void aDoubleCannotCarryEveryDigitOfALargeAmount() throws Exception {
        Object value = load("limit: 12345678901234567.89");

        assertThat(new BigDecimal(value.toString()))
                .isNotEqualByComparingTo("12345678901234567.89");
    }

    @Test
    void aQuotedAmountArrivesAsTheExactString() throws Exception {
        Object value = load("limit: \"200000.00\"");

        assertThat(value).hasToString("200000.00");
        assertThat(new BigDecimal(value.toString())).hasScaleOf(2);
    }
}
