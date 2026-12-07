package za.co.sbsa.sbsa_fraud.web;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import za.co.sbsa.sbsa_fraud.service.TransactionService;
import za.co.sbsa.sbsa_fraud.web.dto.TransactionResponse;

/**
 * Regression test for defect D-08 (found by TC-S02): a reference containing characters
 * that are not allowed in a URL made the Location header fail with 500, after the
 * transaction had already been saved. Fails on release 1.1.0, passes from 1.2.0.
 */
@ExtendWith(MockitoExtension.class)
class LocationHeaderTest {

    private static final String AWKWARD_REF = "1' OR '1'='1 x";

    @Mock
    private TransactionService transactionService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TransactionController(transactionService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("D-08: a reference with spaces and quotes gets 201 and an encoded Location header")
    void awkwardReferenceGetsEncodedLocation() throws Exception {
        when(transactionService.submit(any()))
                .thenReturn(new TransactionResponse(AWKWARD_REF, "Success", List.of(), 5));

        String body = """
                {"transactionRef":"%s","accountNumber":"4128728463","amount":250.00,"channel":"ATM",
                 "transactionType":"POS Purchase","timestamp":"2026-01-15T09:00:00Z"}
                """.formatted(AWKWARD_REF.replace("'", "\\u0027"));

        mockMvc.perform(post("/api/transactions").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/transactions/1'%20OR%20'1'='1%20x")))
                .andExpect(jsonPath("$.transactionRef").value(AWKWARD_REF));
    }
}
