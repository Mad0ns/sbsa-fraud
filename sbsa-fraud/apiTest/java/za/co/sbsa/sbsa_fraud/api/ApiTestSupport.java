package za.co.sbsa.sbsa_fraud.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;

/**
 * Shared set-up for the black-box API tests (WM04).
 * <p>
 * These tests call the running application over HTTP, exactly as a channel would. They
 * never touch the database directly, so they test the whole stack: controller,
 * validation, fraud engine, MySQL and the error handler.
 * <p>
 * <b>Test data.</b> The tests use the seeded accounts from Liquibase changeset 006. Every
 * test picks its own random minute between 2001 and 2010 as its time slot. The seed data
 * is dated 2025, so velocity windows never overlap the seed data, other tests, or earlier
 * runs, and the suite can be run again and again without cleaning the database.
 */
abstract class ApiTestSupport {

    /** Seeded accounts (changeset 006). */
    static final String ACCOUNT_A = "4128728463";
    static final String ACCOUNT_B = "4141227216";
    static final String ACCOUNT_C = "4147338124";

    static final String TRANSACTIONS = "/api/transactions";

    /** Unique per test run, so references never repeat across runs. */
    private static final String RUN_ID = Long.toString(System.currentTimeMillis() / 1000 % 100_000_000L, 36);
    private static final AtomicInteger COUNTER = new AtomicInteger();

    /** This test's time slot. */
    Instant base;

    @BeforeAll
    static void configureRestAssured() {
        RestAssured.baseURI = System.getProperty("baseUrl", "http://localhost:8080");
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();
    }

    @BeforeEach
    void pickTimeSlot() {
        long minutesIn10Years = 10L * 365 * 24 * 60;
        base = Instant.parse("2001-01-01T00:00:00Z")
                .plus(Duration.ofMinutes(ThreadLocalRandom.current().nextLong(minutesIn10Years)));
    }

    /** A reference unique to this run, at most 20 characters (e.g. "A1x9k2p-0007"). */
    static String uniqueRef() {
        return "A" + RUN_ID + "-" + String.format("%04d", COUNTER.incrementAndGet());
    }

    /** Request body with every field supplied; amount is written as a raw JSON number. */
    static String body(String ref, String account, String amount, String channel, String type,
                       String city, Instant timestamp) {
        StringBuilder json = new StringBuilder("{");
        appendField(json, "transactionRef", ref);
        appendField(json, "accountNumber", account);
        if (amount != null) {
            json.append("\"amount\":").append(amount).append(',');
        }
        appendField(json, "channel", channel);
        appendField(json, "transactionType", type);
        appendField(json, "city", city);
        appendField(json, "timestamp", timestamp == null ? null : timestamp.toString());
        json.setLength(json.length() - 1);   // drop the trailing comma
        return json.append('}').toString();
    }

    private static void appendField(StringBuilder json, String name, String value) {
        if (value != null) {
            json.append('"').append(name).append("\":\"").append(escape(value)).append("\",");
        }
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** A valid transaction body: ATM, POS Purchase, Durban. */
    static String validBody(String ref, String account, String amount, Instant timestamp) {
        return body(ref, account, amount, "ATM", "POS Purchase", "Durban", timestamp);
    }

    static RequestSpecification json() {
        return given().contentType(ContentType.JSON).accept(ContentType.JSON);
    }

    /** POSTs a body and returns the response for further checks. */
    static ValidatableResponse post(String body) {
        return json().body(body).when().post(TRANSACTIONS).then();
    }

    /** POSTs a valid transaction and returns its decision ("Success" or "Flagged"). */
    String submit(String account, String amount, Duration offset) {
        return post(validBody(uniqueRef(), account, amount, base.plus(offset)))
                .statusCode(201)
                .extract().path("decision");
    }

    /**
     * NFR-05: an error body must never reveal internals. Applied to every error response.
     */
    static ValidatableResponse noInternals(ValidatableResponse response) {
        return response
                .body(not(containsString("Exception")))
                .body(not(containsString("\tat ")))
                .body(not(containsString("za.co.sbsa")))
                .body(not(containsString("SQL")))
                .body(not(containsString("\"trace\"")));
    }
}
