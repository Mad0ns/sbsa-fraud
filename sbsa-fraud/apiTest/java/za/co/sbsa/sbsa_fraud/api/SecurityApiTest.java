package za.co.sbsa.sbsa_fraud.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.startsWith;

import io.restassured.http.ContentType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Security system tests (WM04 WA0103.02): injection, malformed input, the HTTP contract
 * for unsupported requests, and that errors never reveal internals (NFR-02, NFR-03, NFR-05).
 * <p>
 * TC-S08 to TC-S11 expect correct HTTP status codes (404, 405, 415). On release 1.1.0
 * they fail with 500, which is defect D-06; they pass from release 1.2.0.
 */
class SecurityApiTest extends ApiTestSupport {

    @Test
    @DisplayName("TC-S01: SQL injection in accountNumber is treated as data: 400 INVALID_ACCOUNT")
    void sqlInjectionInAccount() {
        noInternals(post(validBody(uniqueRef(), "' OR '1'='1", "50.00", base))
                .statusCode(400)
                .body("code", equalTo("INVALID_ACCOUNT")));
    }

    @Test
    @DisplayName("TC-S02: SQL injection text in transactionRef is stored and returned literally")
    void sqlInjectionInReferenceStoredLiterally() {
        String ref = "1' OR '1'='1" + uniqueRef().substring(1, 7);   // 18 characters
        post(validBody(ref, ACCOUNT_A, "250.00", base))
                .statusCode(201)
                .body("transactionRef", equalTo(ref));

        given().pathParam("ref", ref)
                .when().get(TRANSACTIONS + "/{ref}")
                .then().statusCode(200)
                .body("transactionRef", equalTo(ref));
    }

    @Test
    @DisplayName("TC-S03: SQL injection in city is treated as data: 400 INVALID_CITY")
    void sqlInjectionInCity() {
        noInternals(post(body(uniqueRef(), ACCOUNT_A, "50.00", "ATM", "POS Purchase",
                "Durban'; DROP TABLE Location; --", base))
                .statusCode(400)
                .body("code", equalTo("INVALID_CITY")));
    }

    @Test
    @DisplayName("TC-S04: malformed JSON returns 400 MALFORMED_REQUEST")
    void malformedJson() {
        noInternals(json().body("{\"transactionRef\": \"X1\", \"amount\": ")
                .when().post(TRANSACTIONS).then()
                .statusCode(400)
                .body("code", equalTo("MALFORMED_REQUEST")));
    }

    @Test
    @DisplayName("TC-S05: a value of the wrong type returns 400 MALFORMED_REQUEST")
    void wrongType() {
        String body = """
                {"transactionRef":"%s","accountNumber":"%s","amount":"fifty","channel":"ATM",
                 "transactionType":"POS Purchase","timestamp":"%s"}
                """.formatted(uniqueRef(), ACCOUNT_A, base);
        noInternals(json().body(body).when().post(TRANSACTIONS).then()
                .statusCode(400)
                .body("code", equalTo("MALFORMED_REQUEST")));
    }

    @Test
    @DisplayName("TC-S06: a 21-character reference returns 400 VALIDATION_FAILED")
    void oversizedReference() {
        noInternals(post(validBody("R".repeat(21), ACCOUNT_A, "50.00", base))
                .statusCode(400)
                .body("code", equalTo("VALIDATION_FAILED")));
    }

    @Test
    @DisplayName("TC-S07: a 10,000-character city is rejected with 400, not a server error")
    void oversizedCity() {
        noInternals(post(body(uniqueRef(), ACCOUNT_A, "50.00", "ATM", "POS Purchase",
                "X".repeat(10_000), base))
                .statusCode(400));
    }

    @Test
    @DisplayName("TC-S08: PUT on a transaction returns 405 (no update operation, NFR-03)")
    void putNotAllowed() {
        noInternals(json().body(validBody("ANY-REF", ACCOUNT_A, "1.00", base))
                .when().put(TRANSACTIONS + "/ANY-REF").then()
                .statusCode(405)
                .body("code", equalTo("METHOD_NOT_ALLOWED")));
    }

    @Test
    @DisplayName("TC-S09: DELETE on a transaction returns 405 (no delete operation, NFR-03)")
    void deleteNotAllowed() {
        noInternals(given().accept(ContentType.JSON)
                .when().delete(TRANSACTIONS + "/ANY-REF").then()
                .statusCode(405)
                .body("code", equalTo("METHOD_NOT_ALLOWED")));
    }

    @Test
    @DisplayName("TC-S10: a body sent as text/plain returns 415")
    void unsupportedMediaType() {
        noInternals(given().contentType(ContentType.TEXT).accept(ContentType.JSON)
                .body(validBody(uniqueRef(), ACCOUNT_A, "50.00", base))
                .when().post(TRANSACTIONS).then()
                .statusCode(415)
                .body("code", equalTo("UNSUPPORTED_MEDIA_TYPE")));
    }

    @Test
    @DisplayName("TC-S11: an unknown address returns 404, not a server error")
    void unknownEndpoint() {
        noInternals(given().accept(ContentType.JSON)
                .when().get("/api/admin/users").then()
                .statusCode(404)
                .body("code", equalTo("NOT_FOUND")));
    }

    @Test
    @DisplayName("TC-S12: script text in a field comes back as JSON, never as HTML")
    void scriptReturnedAsJson() {
        post(body("<script>x</script>", ACCOUNT_A, "50.00", "ATM", "POS Purchase", null, base))
                .contentType(startsWith("application/json"));
        post(body(uniqueRef(), ACCOUNT_A, "50.00", "<script>alert(1)</script>", "POS Purchase", null, base))
                .statusCode(400)
                .contentType(startsWith("application/json"))
                .body("code", equalTo("INVALID_CHANNEL"))
                .body("message", containsString("<script>"));
    }
}
