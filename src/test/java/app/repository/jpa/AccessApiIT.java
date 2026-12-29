package app.repository.jpa;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.admin.password=" + AccessApiIT.ADMIN_PASSWORD)
@Import({PostgresRentalIT.DatabaseConfig.class, AccessApiIT.LegacyDataConfig.class})
class AccessApiIT {
    static final String ADMIN_PASSWORD = "test-fleet-admin-password";
    private static final Credentials ADMIN = new Credentials("admin", ADMIN_PASSWORD);
    private static final long LEGACY_CUSTOMER_ID = 90_001L;
    private static final long OLD_BIKE_ID = 90_001L;
    private static final long DATED_BIKE_ID = 90_002L;
    private static final String LEGACY_CUSTOMER = "/customers/" + LEGACY_CUSTOMER_ID;
    private static final Instant LEGACY_RENTED_AT = Instant.parse("2025-01-02T03:04:05Z");

    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    void clearTestData(@Autowired JdbcTemplate jdbc) {
        // Две старые выдачи и их клиент созданы до миграции V3.
        jdbc.update("delete from bikes where id not in (?, ?)", OLD_BIKE_ID, DATED_BIKE_ID);
        jdbc.update("delete from customers where id <> ?", LEGACY_CUSTOMER_ID);
        jdbc.update("delete from accounts where role = 'USER'");
    }

    @Test
    void registrationAuthenticationAndFleetPermissions() throws Exception {
        var rider = new Credentials("fleet.rider", "test-rider-password");
        assertEquals("intentional-failure", get("/ping", null).path("message").asString());

        var challenge = request(401, "GET", "/accounts/me", null, null);
        assertTrue(challenge.headers().firstValue("WWW-Authenticate").orElseThrow().startsWith("Basic"));
        request(401, "GET", "/bikes", null, null);

        JsonNode registered = body(request(201, "POST", "/accounts", null, rider.registration()));
        assertEquals(rider.username(), registered.path("username").asString());
        assertEquals("USER", registered.path("role").asString());
        assertFalse(registered.has("password"));
        assertFalse(registered.has("passwordHash"));
        assertEquals(registered, get("/accounts/me", rider));
        request(401, "GET", "/accounts/me", new Credentials(rider.username(), "wrong-password"), null);
        request(409, "POST", "/accounts", null, rider.registration());
        request(409, "POST", "/accounts", null, new Credentials("ADMIN", "test-pretend-admin").registration());
        request(400, "POST", "/accounts", null,
                "{\"username\":\"admin.inject\",\"password\":\"test-rider-password\",\"role\":\"ADMIN\"}");
        assertEquals("ADMIN", get("/accounts/me", ADMIN).path("role").asString());

        request(401, "POST", "/bikes", null, bike("Denied Anonymous"));
        request(403, "POST", "/bikes", rider, bike("Denied User"));
        assertTrue(get("/bikes?model=Denied", ADMIN).isEmpty());

        long bikeId = createBike("Permissions Bike");
        String path = "/bikes/" + bikeId;
        request(403, "PUT", path, rider, bike("Denied Update"));
        request(403, "DELETE", path, rider, null);
        assertEquals("Permissions Bike", get(path, ADMIN).path("model").asString());

        assertEquals("Updated Bike", body(request(200, "PUT", path, ADMIN, bike("Updated Bike")))
                .path("model").asString());
        request(204, "DELETE", path, ADMIN, null);
        request(404, "GET", path, rider, null);
    }

    @Test
    void rejectsZeroBytesBeforeSavingCustomersAndBikes() throws Exception {
        var rider = register("nul.rider");
        long id = createBike("Nul check");
        String invalid = "A\\u0000B";
        request(400, "POST", "/customers", rider, customer(invalid));
        request(400, "POST", "/customers/with-rental", rider, customerWithBike(invalid, id));
        request(400, "POST", "/bikes", ADMIN, bike(invalid));
        request(400, "PUT", "/bikes/" + id, ADMIN, bike(invalid));

        assertTrue(get("/customers", rider).isEmpty());
        long customerId = createCustomer(rider, "Valid rider");
        request(400, "PUT", "/customers/" + customerId, rider, customer(invalid));
        assertEquals("Valid rider", get("/customers/" + customerId, rider).path("name").asString());
        var bike = get("/bikes/" + id, ADMIN);
        assertTrue(bike.path("available").asBoolean());
        assertEquals("Nul check", bike.path("model").asString());
    }

    @Test
    void ownershipGuardsMutationsAndRedactsForeignRentalDetails() throws Exception {
        var alice = register("access.alice");
        var bob = register("access.bob");
        long bikeId = createBike("Isolation Rented Bike");
        long freeBikeId = createBike("Isolation Free Bike");
        long aliceId = createCustomer(alice, "Alice Rider");
        long bobId = createCustomer(bob, "Bob Rider");
        String aliceCustomer = "/customers/" + aliceId;
        String bikePath = "/bikes/" + bikeId;

        assertEquals(aliceId, get("/customers", alice).get(0).path("id").asLong());
        assertEquals(1, get("/customers", alice).size());
        assertEquals(bobId, get("/customers?name=Rider&type=regular", bob).get(0).path("id").asLong());
        assertTrue(get("/customers?name=Alice", bob).isEmpty());
        assertEquals(aliceId, get("/customers?name=Alice", ADMIN).get(0).path("id").asLong());
        var update = customer("Alice Updated");
        request(200, "PUT", aliceCustomer, alice, update);

        request(404, "GET", aliceCustomer, bob, null);
        request(404, "PUT", aliceCustomer, bob, customer("Unauthorized Rename"));
        request(404, "DELETE", aliceCustomer, bob, null);
        request(404, "POST", aliceCustomer + "/rentals", bob, rental(freeBikeId));
        assertEquals("Alice Updated", get(aliceCustomer, alice).path("name").asString());
        assertTrue(get("/bikes/" + freeBikeId, ADMIN).path("available").asBoolean());

        request(200, "POST", aliceCustomer + "/rentals", alice, rental(bikeId));
        JsonNode before = get(bikePath, ADMIN);
        assertEquals(aliceId, before.path("customerId").asLong());
        assertEquals(before, get(bikePath, alice));
        assertHiddenRental(get(bikePath, bob), bikeId);
        assertHiddenRental(get("/bikes?model=Isolation%20Rented%20Bike&available=false", bob).get(0), bikeId);
        String joinedList = "/bikes/with-customers?model=Isolation%20Rented%20Bike&available=false";
        JsonNode bobView = get(joinedList, bob).get(0);
        assertHiddenRental(bobView, bikeId);
        assertTrue(bobView.path("customer").isNull());
        assertTrue(bobView.path("rentedAt").isNull());
        JsonNode aliceView = get(joinedList, alice).get(0);
        assertEquals(aliceId, aliceView.path("customer").path("id").asLong());
        assertTrue(aliceView.path("rentedAt").isString());
        assertEquals(aliceView, get(joinedList, ADMIN).get(0));

        request(404, "POST", aliceCustomer + "/returns", bob, rental(bikeId));
        request(409, "POST", "/customers/" + bobId + "/returns", bob, rental(bikeId));
        request(409, "DELETE", bikePath, ADMIN, null);
        assertEquals(before, get(bikePath, ADMIN));
        assertEquals(aliceView, get(joinedList, ADMIN).get(0));

        request(200, "POST", aliceCustomer + "/returns", alice, rental(bikeId));
        assertTrue(get(bikePath, bob).path("available").asBoolean());
        request(204, "DELETE", aliceCustomer, alice, null);
        request(404, "GET", aliceCustomer, ADMIN, null);
    }

    @Test
    void concurrentRequestsRespectUniqueLoginsAndBikeAvailability() throws Exception {
        var first = new Credentials("race.rider", "first-test-password");
        var second = new Credentials("RACE.RIDER", "second-test-password");
        List<HttpResponse<String>> registration = concurrently(
                () -> send("POST", "/accounts", null, first.registration()),
                () -> send("POST", "/accounts", null, second.registration()));
        assertOneSuccessAndOneConflict(registration, 201);
        int winner = registration.get(0).statusCode() == 201 ? 0 : 1;
        var accounts = List.of(first, second);
        assertEquals("race.rider", get("/accounts/me", accounts.get(winner)).path("username").asString());
        request(401, "GET", "/accounts/me", accounts.get(1 - winner), null);

        var alice = register("race.alice");
        var bob = register("race.bob");
        long bikeId = createBike("Concurrent Bike");
        List<HttpResponse<String>> rentals = concurrently(
                () -> send("POST", "/customers/with-rental", alice, customerWithBike("Concurrent Alice", bikeId)),
                () -> send("POST", "/customers/with-rental", bob, customerWithBike("Concurrent Bob", bikeId)));
        assertOneSuccessAndOneConflict(rentals, 201);
        boolean aliceWon = rentals.get(0).statusCode() == 201;
        long authorizedId = body(rentals.get(aliceWon ? 0 : 1)).path("customer").path("id").asLong();
        assertEquals(authorizedId, get("/bikes/" + bikeId, ADMIN).path("customerId").asLong());
        assertEquals(authorizedId, get("/customers?name=Concurrent", ADMIN).get(0).path("id").asLong());
        assertEquals(1, get("/customers?name=Concurrent", ADMIN).size());
        assertTrue(get("/customers", aliceWon ? bob : alice).isEmpty());
    }

    @Test
    @Sql(statements = "update bikes set customer_id = " + LEGACY_CUSTOMER_ID
            + ", rented_at = null where id = " + OLD_BIKE_ID, executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
    void priorFlywayDataRetainsCustomersAndRentalDatesAndCanBeServiced() throws Exception {
        var rider = register("legacy.rider");
        request(404, "GET", LEGACY_CUSTOMER, rider, null);
        assertTrue(get("/customers?name=Legacy", rider).isEmpty());
        JsonNode customer = get(LEGACY_CUSTOMER, ADMIN);
        assertEquals("Legacy Rider", customer.path("name").asString());
        assertEquals("premium", customer.path("type").asString());

        String path = "/bikes/with-customers?model=Legacy&available=false";
        JsonNode rentals = get(path, ADMIN);
        assertEquals(2, rentals.size());
        JsonNode oldBike = rentals.get(0);
        assertEquals(OLD_BIKE_ID, oldBike.path("id").asLong());
        assertEquals("Legacy V1 Bike", oldBike.path("model").asString());
        assertEquals(LEGACY_CUSTOMER_ID, oldBike.path("customer").path("id").asLong());
        assertTrue(oldBike.path("rentedAt").isNull());
        JsonNode datedBike = rentals.get(1);
        assertEquals(DATED_BIKE_ID, datedBike.path("id").asLong());
        assertEquals(LEGACY_CUSTOMER_ID, datedBike.path("customer").path("id").asLong());
        assertEquals(LEGACY_RENTED_AT, Instant.parse(datedBike.path("rentedAt").asString()));
        assertHiddenRental(get(path, rider).get(0), OLD_BIKE_ID);

        request(200, "POST", LEGACY_CUSTOMER + "/returns", ADMIN, rental(OLD_BIKE_ID));
        request(200, "POST", LEGACY_CUSTOMER + "/rentals", ADMIN, rental(OLD_BIKE_ID));
        JsonNode after = get(path, ADMIN);
        assertEquals(OLD_BIKE_ID, after.get(0).path("id").asLong());
        assertTrue(Instant.parse(after.get(0).path("rentedAt").asString()).isAfter(LEGACY_RENTED_AT));
        assertEquals(datedBike, after.get(1));
    }

    private static void assertHiddenRental(JsonNode bike, long id) {
        assertEquals(id, bike.path("id").asLong());
        assertFalse(bike.path("available").asBoolean(true));
        assertTrue(bike.path("customerId").isNull() || !bike.has("customerId"));
    }

    private Credentials register(String username) throws Exception {
        var account = new Credentials(username, "test-rider-password");
        request(201, "POST", "/accounts", null, account.registration());
        return account;
    }

    private long createBike(String model) throws Exception {
        return body(request(201, "POST", "/bikes", ADMIN, bike(model))).path("id").asLong();
    }

    private long createCustomer(Credentials account, String name) throws Exception {
        return body(request(201, "POST", "/customers", account, customer(name))).path("id").asLong();
    }

    private JsonNode get(String path, Credentials account) throws Exception {
        return body(request(200, "GET", path, account, null));
    }

    private JsonNode body(HttpResponse<String> response) {
        return json.readTree(response.body());
    }

    private HttpResponse<String> request(int status, String method, String path, Credentials account, String body)
            throws IOException, InterruptedException {
        var response = send(method, path, account, body);
        assertEquals(status, response.statusCode(), () -> method + " " + path + ": " + response.body());
        return response;
    }

    private HttpResponse<String> send(String method, String path, Credentials account, String body)
            throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(20));
        if (account != null) {
            request.header("Authorization", account.authorization());
        }
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body));
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static <T> List<T> concurrently(Callable<T> first, Callable<T> second) throws Exception {
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var firstResult = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return first.call();
            });
            var secondResult = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return second.call();
            });
            return List.of(firstResult.get(25, TimeUnit.SECONDS), secondResult.get(25, TimeUnit.SECONDS));
        }
    }

    private static void assertOneSuccessAndOneConflict(List<HttpResponse<String>> responses, int successStatus) {
        assertEquals(List.of(successStatus, 409), responses.stream().map(HttpResponse::statusCode).sorted().toList(),
                () -> responses.stream().map(HttpResponse::body).toList().toString());
    }

    private static String bike(String model) {
        return "{\"model\":\"%s\"}".formatted(model);
    }

    private static String customer(String name) {
        return "{\"name\":\"%s\",\"type\":\"regular\"}".formatted(name);
    }

    private static String rental(long bikeId) {
        return "{\"bikeId\":%d}".formatted(bikeId);
    }

    private static String customerWithBike(String name, long bikeId) {
        return "{\"name\":\"%s\",\"type\":\"regular\",\"bikeId\":%d}".formatted(name, bikeId);
    }

    private record Credentials(String username, String password) {
        String authorization() {
            return "Basic " + Base64.getEncoder().encodeToString((username + ":" + password)
                    .getBytes(StandardCharsets.UTF_8));
        }

        String registration() {
            return "{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class LegacyDataConfig {
        @Bean
        FlywayMigrationStrategy migrateWithExistingData() {
            return flyway -> {
                var previous = Flyway.configure().configuration(flyway.getConfiguration());
                var jdbc = new JdbcTemplate(flyway.getConfiguration().getDataSource());
                previous.target("1").load().migrate();
                jdbc.update("insert into customers (id, name, type) values (?, 'Legacy Rider', 'premium')",
                        LEGACY_CUSTOMER_ID);
                jdbc.update("insert into bikes (id, model, customer_id) values (?, 'Legacy V1 Bike', ?)",
                        OLD_BIKE_ID, LEGACY_CUSTOMER_ID);
                previous.target("2").load().migrate();
                jdbc.update("""
                        insert into bikes (id, model, customer_id, rented_at)
                        values (?, 'Legacy V2 Bike', ?, timestamptz '2025-01-02 03:04:05+00')
                        """, DATED_BIKE_ID, LEGACY_CUSTOMER_ID);
                flyway.migrate();
            };
        }
    }
}
