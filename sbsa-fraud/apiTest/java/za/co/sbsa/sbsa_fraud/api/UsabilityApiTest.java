package za.co.sbsa.sbsa_fraud.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.notNullValue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Usability system tests (WM04 WA0103.02). The users of this API are developers of the
 * channels that call it, so usability means: can they discover it, and do the errors tell
 * them exactly what to fix?
 * <p>
 * TC-U04 expects every invalid field to be reported. On release 1.1.0 only the first one
 * is, which is defect D-07; it passes from release 1.2.0.
 */
class UsabilityApiTest extends ApiTestSupport {

    @Test
    @DisplayName("TC-U01: Swagger UI page loads in the browser")
    void swaggerUiLoads() {
        given().when().get("/swagger-ui/index.html").then()
                .statusCode(200)
                .body(containsString("Swagger UI"));
    }

    @Test
    @DisplayName("TC-U02: OpenAPI document describes both endpoints with summaries")
    void openApiDescribesEndpoints() {
        given().accept("application/json").when().get("/v3/api-docs").then()
                .statusCode(200)
                .body("info.title", equalTo("SBSA Fraud Monitoring API"))
                .body("paths.'/api/transactions'.post.summary", equalTo("Submit a transaction"))
                .body("paths.'/api/transactions/{transactionRef}'.get.summary", equalTo("Look up a transaction"));
    }

    @Test
    @DisplayName("TC-U03: a validation error names the field and the rule it broke")
    void validationErrorNamesField() {
        post(validBody(uniqueRef(), ACCOUNT_A, "0", base))
                .statusCode(400)
                .body("message", allOf(containsString("amount"), containsString("0.01")));
    }

    @Test
    @DisplayName("TC-U04: when several fields are invalid, every one is reported")
    void everyInvalidFieldReported() {
        // Blank reference, zero amount and no timestamp, all in one request.
        post(body("", ACCOUNT_A, "0", "ATM", "POS Purchase", null, null))
                .statusCode(400)
                .body("code", equalTo("VALIDATION_FAILED"))
                .body("message", allOf(
                        containsString("transactionRef"),
                        containsString("amount"),
                        containsString("timestamp")));
    }

    @Test
    @DisplayName("TC-U05: every error has a machine-readable UPPER_SNAKE_CASE code and a message")
    void errorShape() {
        post(validBody(uniqueRef(), "9999999999", "50.00", base))
                .statusCode(400)
                .body("code", matchesPattern("[A-Z][A-Z_]+"))
                .body("message", notNullValue());
    }

    @Test
    @DisplayName("TC-U06: the Location header of a new transaction can be followed to read it")
    void locationHeaderWorks() {
        String location = post(validBody(uniqueRef(), ACCOUNT_A, "250.00", base))
                .statusCode(201)
                .extract().header("Location");

        given().when().get(location).then()
                .statusCode(200)
                .body("status", equalTo("Success"));
    }
}
