package za.co.sbsa.sbsa_fraud.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Functional system tests: FR-01 to FR-11 through the public API (WM04 WA0103.01).
 * Test case IDs match the WA0102 test case workbook.
 */
class FunctionalApiTest extends ApiTestSupport {

    @Nested
    @DisplayName("Submit and look up (FR-01, FR-10, FR-11)")
    class SubmitAndLookUp {

        @Test
        @DisplayName("TC-F01: valid transaction returns 201, Location header and the decision")
        void validTransactionAccepted() {
            String ref = uniqueRef();
            post(validBody(ref, ACCOUNT_A, "250.00", base))
                    .statusCode(201)
                    .header("Location", endsWith(TRANSACTIONS + "/" + ref))
                    .body("transactionRef", equalTo(ref))
                    .body("decision", equalTo("Success"))
                    .body("rulesFired", empty())
                    .body("processingMs", greaterThanOrEqualTo(0));
        }

        @Test
        @DisplayName("TC-F02: GET returns the stored transaction with its status and no alerts")
        void lookUpReturnsDetails() {
            String ref = uniqueRef();
            post(validBody(ref, ACCOUNT_A, "250.00", base)).statusCode(201);

            given().when().get(TRANSACTIONS + "/" + ref).then()
                    .statusCode(200)
                    .body("transactionRef", equalTo(ref))
                    .body("accountNumber", equalTo(ACCOUNT_A))
                    .body("amount", equalTo(250.0f))
                    .body("status", equalTo("Success"))
                    .body("alerts", empty());
        }

        @Test
        @DisplayName("TC-F13: city is optional; a transaction without one is accepted")
        void cityOptional() {
            post(body(uniqueRef(), ACCOUNT_A, "75.00", "Mobile App", "Online Transfer", null, base))
                    .statusCode(201)
                    .body("decision", equalTo("Success"));
        }

        @Test
        @DisplayName("TC-F23: unknown reference returns 404 TRANSACTION_NOT_FOUND")
        void unknownReference() {
            noInternals(given().when().get(TRANSACTIONS + "/NO-SUCH-REF-0001").then()
                    .statusCode(404)
                    .body("code", equalTo("TRANSACTION_NOT_FOUND")));
        }
    }

    @Nested
    @DisplayName("Validation (FR-02)")
    class Validation {

        @Test
        @DisplayName("TC-F03: unknown account returns 400 INVALID_ACCOUNT")
        void unknownAccount() {
            noInternals(post(validBody(uniqueRef(), "9999999999", "50.00", base))
                    .statusCode(400)
                    .body("code", equalTo("INVALID_ACCOUNT")));
        }

        @Test
        @DisplayName("TC-F04: amount of zero returns 400 VALIDATION_FAILED")
        void zeroAmount() {
            noInternals(post(validBody(uniqueRef(), ACCOUNT_A, "0", base))
                    .statusCode(400)
                    .body("code", equalTo("VALIDATION_FAILED")));
        }

        @Test
        @DisplayName("TC-F05: negative amount returns 400 VALIDATION_FAILED")
        void negativeAmount() {
            noInternals(post(validBody(uniqueRef(), ACCOUNT_A, "-50.00", base))
                    .statusCode(400)
                    .body("code", equalTo("VALIDATION_FAILED")));
        }

        @Test
        @DisplayName("TC-F06: amount with three decimal places returns 400 VALIDATION_FAILED")
        void tooManyDecimals() {
            noInternals(post(validBody(uniqueRef(), ACCOUNT_A, "10.005", base))
                    .statusCode(400)
                    .body("code", equalTo("VALIDATION_FAILED")));
        }

        @Test
        @DisplayName("TC-F07: unknown channel returns 400 INVALID_CHANNEL")
        void unknownChannel() {
            noInternals(post(body(uniqueRef(), ACCOUNT_A, "50.00", "Fax", "POS Purchase", null, base))
                    .statusCode(400)
                    .body("code", equalTo("INVALID_CHANNEL")));
        }

        @Test
        @DisplayName("TC-F08: unknown transaction type returns 400 INVALID_TRANSACTION_TYPE")
        void unknownType() {
            noInternals(post(body(uniqueRef(), ACCOUNT_A, "50.00", "ATM", "Lottery", null, base))
                    .statusCode(400)
                    .body("code", equalTo("INVALID_TRANSACTION_TYPE")));
        }

        @Test
        @DisplayName("TC-F09: unknown city returns 400 INVALID_CITY")
        void unknownCity() {
            noInternals(post(body(uniqueRef(), ACCOUNT_A, "50.00", "ATM", "POS Purchase", "Atlantis", base))
                    .statusCode(400)
                    .body("code", equalTo("INVALID_CITY")));
        }

        @Test
        @DisplayName("TC-F10: missing timestamp returns 400 VALIDATION_FAILED")
        void missingTimestamp() {
            noInternals(post(body(uniqueRef(), ACCOUNT_A, "50.00", "ATM", "POS Purchase", null, null))
                    .statusCode(400)
                    .body("code", equalTo("VALIDATION_FAILED")));
        }

        @Test
        @DisplayName("TC-F11: timestamp 10 minutes in the future returns 400 INVALID_TIMESTAMP")
        void futureTimestamp() {
            Instant future = Instant.now().plus(Duration.ofMinutes(10));
            noInternals(post(validBody(uniqueRef(), ACCOUNT_A, "50.00", future))
                    .statusCode(400)
                    .body("code", equalTo("INVALID_TIMESTAMP")));
        }

        @Test
        @DisplayName("TC-F12: timestamp 4 minutes in the future is accepted (5-minute clock skew)")
        void smallClockSkewAccepted() {
            Instant nearFuture = Instant.now().plus(Duration.ofMinutes(4));
            post(validBody(uniqueRef(), ACCOUNT_C, "500.00", nearFuture))
                    .statusCode(201);
        }
    }

    @Nested
    @DisplayName("Duplicates (FR-03)")
    class Duplicates {

        @Test
        @DisplayName("TC-F14: the same reference twice returns 409 DUPLICATE_TRANSACTION")
        void duplicateRejected() {
            String body = validBody(uniqueRef(), ACCOUNT_A, "250.00", base);
            post(body).statusCode(201);
            noInternals(post(body)
                    .statusCode(409)
                    .body("code", equalTo("DUPLICATE_TRANSACTION")));
        }
    }

    @Nested
    @DisplayName("Velocity rule (FR-04, FR-05, FR-07, FR-08)")
    class Velocity {

        private List<String> burst(String account, String amount, int count, Duration spacing) {
            List<String> decisions = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                decisions.add(submit(account, amount, spacing.multipliedBy(i)));
            }
            return decisions;
        }

        @Test
        @DisplayName("TC-F15: four micro-transactions within 10 minutes are all approved")
        void fourApproved() {
            assertThat(burst(ACCOUNT_A, "50.00", 4, Duration.ofMinutes(2)))
                    .containsOnly("Success");
        }

        @Test
        @DisplayName("TC-F16: the fifth micro-transaction within 10 minutes is Flagged by VELOCITY_MICRO")
        void fifthFlagged() {
            assertThat(burst(ACCOUNT_A, "50.00", 4, Duration.ofMinutes(2))).containsOnly("Success");

            post(validBody(uniqueRef(), ACCOUNT_A, "50.00", base.plus(Duration.ofMinutes(9))))
                    .statusCode(201)
                    .body("decision", equalTo("Flagged"))
                    .body("rulesFired", hasSize(1))
                    .body("rulesFired[0]", equalTo("VELOCITY_MICRO"));
        }

        @Test
        @DisplayName("TC-F17: a flagged transaction shows an Open VELOCITY_MICRO alert on lookup")
        void flaggedHasOpenAlert() {
            burst(ACCOUNT_A, "50.00", 4, Duration.ofMinutes(1));
            String ref = uniqueRef();
            post(validBody(ref, ACCOUNT_A, "50.00", base.plus(Duration.ofMinutes(5)))).statusCode(201);

            given().when().get(TRANSACTIONS + "/" + ref).then()
                    .statusCode(200)
                    .body("status", equalTo("Flagged"))
                    .body("alerts", hasSize(1))
                    .body("alerts[0].ruleCode", equalTo("VELOCITY_MICRO"))
                    .body("alerts[0].status", equalTo("Open"))
                    .body("alerts[0].createdAt", notNullValue());
        }

        @Test
        @DisplayName("TC-F18: R100.00 exactly counts as a micro-transaction (boundary)")
        void ceilingIsInclusive() {
            assertThat(burst(ACCOUNT_A, "100.00", 5, Duration.ofMinutes(1)))
                    .containsExactly("Success", "Success", "Success", "Success", "Flagged");
        }

        @Test
        @DisplayName("TC-F19: R100.01 is not a micro-transaction (boundary)")
        void aboveCeilingIgnored() {
            assertThat(burst(ACCOUNT_A, "100.01", 6, Duration.ofMinutes(1)))
                    .containsOnly("Success");
        }

        @Test
        @DisplayName("TC-F20: fifth exactly 10 minutes after the first is approved (window start excluded)")
        void exactlyTenMinutesApproved() {
            submit(ACCOUNT_B, "50.00", Duration.ZERO);
            submit(ACCOUNT_B, "50.00", Duration.ofMinutes(3));
            submit(ACCOUNT_B, "50.00", Duration.ofMinutes(6));
            submit(ACCOUNT_B, "50.00", Duration.ofMinutes(8));
            assertThat(submit(ACCOUNT_B, "50.00", Duration.ofMinutes(10))).isEqualTo("Success");
        }

        @Test
        @DisplayName("TC-F21: fifth at 9 min 59 s after the first is Flagged (inside the window)")
        void justInsideWindowFlagged() {
            submit(ACCOUNT_B, "50.00", Duration.ZERO);
            submit(ACCOUNT_B, "50.00", Duration.ofMinutes(3));
            submit(ACCOUNT_B, "50.00", Duration.ofMinutes(6));
            submit(ACCOUNT_B, "50.00", Duration.ofMinutes(8));
            assertThat(submit(ACCOUNT_B, "50.00", Duration.ofSeconds(599))).isEqualTo("Flagged");
        }

        @Test
        @DisplayName("TC-F22: micro-transactions on different accounts are counted separately")
        void accountsSeparate() {
            burst(ACCOUNT_A, "50.00", 4, Duration.ofMinutes(1));
            assertThat(submit(ACCOUNT_C, "50.00", Duration.ofMinutes(5))).isEqualTo("Success");
        }

        @Test
        @DisplayName("TC-F24: rejected requests do not count towards the velocity limit")
        void rejectedRequestsNotCounted() {
            burst(ACCOUNT_A, "50.00", 3, Duration.ofMinutes(1));
            for (int i = 0; i < 3; i++) {
                post(body(uniqueRef(), ACCOUNT_A, "50.00", "ATM", "POS Purchase", "Atlantis",
                        base.plus(Duration.ofMinutes(4)))).statusCode(400);
            }
            assertThat(submit(ACCOUNT_A, "50.00", Duration.ofMinutes(5))).isEqualTo("Success");
        }

        @Test
        @DisplayName("TC-F25: a flagged transaction still counts, so the sixth is Flagged too")
        void flaggedTransactionsCount() {
            assertThat(burst(ACCOUNT_A, "50.00", 6, Duration.ofSeconds(30)))
                    .containsExactly("Success", "Success", "Success", "Success", "Flagged", "Flagged");
        }
    }
}
