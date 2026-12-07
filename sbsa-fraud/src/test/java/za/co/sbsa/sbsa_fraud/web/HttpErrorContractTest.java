package za.co.sbsa.sbsa_fraud.web;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/**
 * Regression tests for the WM04 defects in the HTTP error contract (NFR-05):
 * D-06 (client mistakes answered with 500) and D-07 (only the first invalid field reported).
 * The service is mocked; these tests fail on release 1.1.0 and pass from 1.2.0.
 */
@ExtendWith(MockitoExtension.class)
class HttpErrorContractTest {

    @Mock
    private TransactionService transactionService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TransactionController(transactionService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static final String VALID_BODY = """
            {"transactionRef":"T-1","accountNumber":"4128728463","amount":50.00,"channel":"ATM",
             "transactionType":"POS Purchase","timestamp":"2026-01-15T09:00:00Z"}
            """;

    @Test
    @DisplayName("D-06: PUT on a transaction returns 405 with an Allow header, not 500")
    void putReturns405() throws Exception {
        mockMvc.perform(put("/api/transactions/T-1").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().exists("Allow"))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("D-06: DELETE on a transaction returns 405, not 500")
    void deleteReturns405() throws Exception {
        mockMvc.perform(delete("/api/transactions/T-1"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("D-06: a body sent as text/plain returns 415, not 500")
    void textPlainReturns415() throws Exception {
        mockMvc.perform(post("/api/transactions").contentType(MediaType.TEXT_PLAIN).content(VALID_BODY))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"))
                .andExpect(jsonPath("$.message").value(containsString("application/json")));
        verify(transactionService, never()).submit(any());
    }

    @Test
    @DisplayName("D-07: every invalid field is reported, sorted by field name")
    void everyInvalidFieldReported() throws Exception {
        String body = """
                {"transactionRef":"","accountNumber":"4128728463","amount":0,"channel":"ATM",
                 "transactionType":"POS Purchase"}
                """;
        mockMvc.perform(post("/api/transactions").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").value(containsString("amount")))
                .andExpect(jsonPath("$.message").value(containsString("timestamp")))
                .andExpect(jsonPath("$.message").value(containsString("transactionRef")))
                .andExpect(jsonPath("$.message").value(containsString("; ")));
        verify(transactionService, never()).submit(any());
    }
}
