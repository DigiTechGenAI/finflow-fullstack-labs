package com.digitechgenai.finflow;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FinflowApplicationTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void startsWithTheDefaultPolicyAndServesIt() {
        assertThat(mvc.get().uri("/api/v1/transfer-policy"))
                .hasStatusOk()
                .bodyJson().extractingPath("$.limits[0].maxSingleAmount").isEqualTo("9000.00");
    }
}
