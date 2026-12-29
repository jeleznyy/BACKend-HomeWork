package app.repository.jpa;

import app.model.AccountAccess;
import app.model.Bike;
import app.model.BikeSummary;
import app.model.BikeWithCustomer;
import app.model.Customer;
import app.service.ConflictException;
import app.service.RentalService;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Import(PostgresRentalIT.DatabaseConfig.class)
@Sql(statements = "truncate table bikes, customers restart identity")
class PostgresRentalIT {
    private static final AccountAccess ADMIN = new AccountAccess(1, true);

    @Autowired
    private RentalService service;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @TestConfiguration(proxyBeanMethods = false)
    static class DatabaseConfig {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:18");
        }
    }

    @Test
    void bikeListLoadsFortyCustomersInOneQuery() {
        String model = "Test list";
        Bike free = service.createBike(ADMIN, model);
        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        long before = statistics.getPrepareStatementCount();

        var smallList = service.getBikesWithCustomers(ADMIN, model, null);

        assertEquals(1L, statistics.getPrepareStatementCount() - before);
        assertEquals(1, smallList.size());

        var rentals = new ArrayList<RentalService.RentalReceipt>();
        for (int i = 0; i < 40; i++) {
            Bike bike = service.createBike(ADMIN, model);
            rentals.add(service.createCustomerWithRental(ADMIN, "Rider " + i, "regular", bike.getId()));
        }
        before = statistics.getPrepareStatementCount();

        var bikes = service.getBikesWithCustomers(ADMIN, model, null);

        assertEquals(1L, statistics.getPrepareStatementCount() - before);
        assertEquals(41, bikes.size());
        assertEquals(free.getId(), bikes.getFirst().id());
        assertNull(bikes.getFirst().customer());
        assertNull(bikes.getFirst().rentedAt());
        for (int i = 0; i < rentals.size(); i++) {
            var rental = rentals.get(i);
            var item = bikes.get(i + 1);
            assertEquals(rental.bike().getId(), item.id());
            assertEquals(rental.customer().getId(), item.customer().getId());
            assertEquals("Rider " + i, item.customer().getName());
            assertNotNull(item.rentedAt());
        }
    }

    @Test
    void listFiltersMatchLiteralSubstringsAndAvailability() {
        String marker = "Match";
        String fragment = marker + "%_\\";
        Bike free = service.createBike(ADMIN, fragment + " free");
        Bike occupied = service.createBike(ADMIN, fragment + " occupied");
        service.createBike(ADMIN, marker + "12 other");
        Customer regular = service.createCustomer(ADMIN, fragment + " regular", "regular");
        Customer premium = service.createCustomer(ADMIN, fragment + " premium", "premium");
        service.rentBike(ADMIN, regular.getId(), occupied.getId());

        assertEquals(List.of(free.getId(), occupied.getId()),
                service.getBikes(ADMIN, fragment, null).stream().map(BikeSummary::id).toList());
        assertEquals(List.of(free.getId()),
                service.getBikes(ADMIN, fragment, true).stream().map(BikeSummary::id).toList());
        assertEquals(List.of(occupied.getId()),
                service.getBikes(ADMIN, fragment, false).stream().map(BikeSummary::id).toList());
        assertEquals(List.of(occupied.getId()),
                service.getBikesWithCustomers(ADMIN, fragment, false).stream().map(BikeWithCustomer::id).toList());
        assertEquals(List.of(free.getId()),
                service.getBikesWithCustomers(ADMIN, fragment, true).stream().map(BikeWithCustomer::id).toList());
        assertTrue(service.getBikes(ADMIN, "match", null).isEmpty());
        assertEquals(List.of(regular.getId(), premium.getId()),
                service.getCustomers(ADMIN, fragment, null).stream().map(Customer::getId).toList());
        assertEquals(List.of(premium.getId()),
                service.getCustomers(ADMIN, fragment, "premium").stream().map(Customer::getId).toList());
        assertTrue(service.getBikes(ADMIN, marker + "\0", null).isEmpty());
        assertTrue(service.getBikesWithCustomers(ADMIN, marker + "\0", null).isEmpty());
        assertTrue(service.getCustomers(ADMIN, marker + "\0", null).isEmpty());
    }

    @Test
    void legacyRentalKeepsUnknownTimeUntilBikeIsRentedAgain() {
        String model = "Legacy rental";
        long customerId = service.createCustomer(ADMIN, "Legacy rider", "regular").getId();
        long bikeId = jdbc.queryForObject("insert into bikes (model, customer_id) values (?, ?) returning id",
                Long.class, model, customerId);

        service.updateBike(ADMIN, bikeId, model + " updated");

        var bike = service.getBikesWithCustomers(ADMIN, model, false).getFirst();
        assertEquals(bikeId, bike.id());
        assertFalse(bike.available());
        assertEquals(customerId, bike.customer().getId());
        assertNull(bike.rentedAt());
        assertTrue(service.getBikesWithCustomers(ADMIN, model, true).isEmpty());

        service.returnBike(ADMIN, customerId, bikeId);
        service.rentBike(ADMIN, customerId, bikeId);

        assertNotNull(rentedAt(bikeId));
    }

    @Test
    void rentalAndReturnSaveCustomerLinkInDatabase() {
        long customerId = service.createCustomer(ADMIN, "Anna", "regular").getId();
        long bikeId = service.createBike(ADMIN, "Stels").getId();

        service.rentBike(ADMIN, customerId, bikeId);

        assertEquals(Long.valueOf(customerId), service.getBike(ADMIN, bikeId).customerId());
        assertEquals("Anna", jdbc.queryForObject("""
                select c.name from bikes b join customers c on b.customer_id = c.id where b.id = ?
                """, String.class, bikeId));
        assertThrows(ConflictException.class, () -> service.deleteCustomer(ADMIN, customerId));
        OffsetDateTime rentedAt = rentedAt(bikeId);
        assertNotNull(rentedAt);

        service.updateBike(ADMIN, bikeId, "Trek");
        assertEquals(rentedAt, rentedAt(bikeId));

        service.returnBike(ADMIN, customerId, bikeId);

        assertNull(jdbc.queryForObject("select customer_id from bikes where id = ?", Long.class, bikeId));
        assertNull(rentedAt(bikeId));
    }

    @Test
    void occupiedBikeRollsBackNewCustomer() {
        long bikeId = service.createBike(ADMIN, "Stels").getId();
        var rental = service.createCustomerWithRental(ADMIN, "First rider", "regular", bikeId);
        long customerId = rental.customer().getId();
        OffsetDateTime rentedAt = rentedAt(bikeId);
        assertEquals(Long.valueOf(customerId), service.getBike(ADMIN, bikeId).customerId());
        assertNotNull(rentedAt);

        String rejectedName = "Rejected rider";
        var rejected = assertThrows(ConflictException.class,
                () -> service.createCustomerWithRental(ADMIN, rejectedName, "premium", bikeId));

        assertEquals("Велосипед уже выдан", rejected.getMessage());
        assertTrue(service.getCustomers(ADMIN, rejectedName, null).isEmpty());
        assertEquals(Long.valueOf(customerId), service.getBike(ADMIN, bikeId).customerId());
        assertEquals(rentedAt, rentedAt(bikeId));
    }

    @Test
    void concurrentRentalsRespectCustomerLimit() throws Exception {
        long customerId = service.createCustomer(ADMIN, "Oleg", "regular").getId();
        long firstBike = service.createBike(ADMIN, "Stels").getId();
        long secondBike = service.createBike(ADMIN, "Trek").getId();
        CyclicBarrier start = new CyclicBarrier(2);

        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> tryRent(start, customerId, firstBike));
            var second = pool.submit(() -> tryRent(start, customerId, secondBike));

            boolean firstRented = first.get(15, TimeUnit.SECONDS);
            boolean secondRented = second.get(15, TimeUnit.SECONDS);
            assertNotEquals(firstRented, secondRented);
            assertEquals(1L, jdbc.queryForObject(
                    "select count(*) from bikes where customer_id = ?", Long.class, customerId));
        }
    }

    private boolean tryRent(CyclicBarrier start, long customerId, long bikeId) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        try {
            service.rentBike(ADMIN, customerId, bikeId);
            return true;
        } catch (ConflictException rejected) {
            return false;
        }
    }

    private OffsetDateTime rentedAt(long bikeId) {
        return jdbc.queryForObject("select rented_at from bikes where id = ?",
                OffsetDateTime.class, bikeId);
    }
}
