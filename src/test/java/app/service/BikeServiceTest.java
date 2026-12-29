package app.service;

import app.model.AccountAccess;
import app.model.Bike;
import app.model.BikeSummary;
import app.model.Customer;
import app.repository.InMemoryRentalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BikeServiceTest {
    private static final AccountAccess ADMIN = new AccountAccess(1, true);

    private RentalService service;

    @BeforeEach
    void setUp() {
        service = new RentalService(new InMemoryRentalRepository());
    }

    @Test
    void filtersBikesWithCustomersByModelAndAvailability() {
        Bike rented = service.createBike(ADMIN, "Stels Pilot");
        Bike free = service.createBike(ADMIN, "Stels Navigator");
        service.createBike(ADMIN, "Trek");
        Customer customer = service.createCustomer(ADMIN, "Anna", "regular");
        service.rentBike(ADMIN, customer.getId(), rented.getId());

        var rentedBikes = service.getBikesWithCustomers(ADMIN, "Stels", false);
        var freeBikes = service.getBikesWithCustomers(ADMIN, "Stels", true);

        assertEquals(1, rentedBikes.size());
        assertEquals(rented.getId(), rentedBikes.getFirst().id());
        assertEquals(customer.getId(), rentedBikes.getFirst().customer().getId());
        assertEquals(1, freeBikes.size());
        assertEquals(free.getId(), freeBikes.getFirst().id());
        assertNull(freeBikes.getFirst().customer());
    }

    @Test
    void newServiceHasNoResources() {
        assertTrue(service.getBikes(ADMIN, null, null).isEmpty());
        assertTrue(service.getCustomers(ADMIN, null, null).isEmpty());
    }

    @Test
    void createsAndFindsBike() {
        Bike bike = service.createBike(ADMIN, "  Stels  ");

        assertEquals(1, bike.getId());
        assertEquals("Stels", service.getBike(ADMIN, bike.getId()).model());
        assertTrue(bike.isAvailable());
        assertNull(bike.getCustomerId());
    }

    @Test
    void rejectsEmptyAndNullText() {
        assertThrows(IllegalArgumentException.class, () -> service.createBike(ADMIN, null));
        assertThrows(IllegalArgumentException.class, () -> service.createBike(ADMIN, ""));
        assertThrows(IllegalArgumentException.class, () -> service.createBike(ADMIN, " \t "));
        assertThrows(IllegalArgumentException.class, () -> service.createCustomer(ADMIN, null, "regular"));
        assertThrows(IllegalArgumentException.class, () -> service.createCustomer(ADMIN, "", "regular"));
        assertThrows(IllegalArgumentException.class, () -> service.createCustomer(ADMIN, " \t ", "regular"));

        assertTrue(service.getBikes(ADMIN, null, null).isEmpty());
        assertTrue(service.getCustomers(ADMIN, null, null).isEmpty());
    }

    @Test
    void rejectsZeroBytesEvenAtTheEdgesBeforeTrimming() {
        Customer customer = service.createCustomer(ADMIN, "Anna", "regular");
        Bike bike = service.createBike(ADMIN, "Stels");

        assertThrows(IllegalArgumentException.class, () -> service.createCustomer(ADMIN, "A\0B", "regular"));
        assertThrows(IllegalArgumentException.class, () -> service.createBike(ADMIN, "A\0B"));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateCustomer(ADMIN, customer.getId(), "\0Anna", "premium"));
        assertThrows(IllegalArgumentException.class, () -> service.updateBike(ADMIN, bike.getId(), "Trek\0"));

        assertEquals("regular", service.getCustomer(ADMIN, customer.getId()).getType());
        assertEquals("Stels", service.getBike(ADMIN, bike.getId()).model());
    }

    @Test
    void checksLengthAfterTrimming() {
        String text = "x".repeat(100);

        assertEquals(text, service.createBike(ADMIN, " " + text + " ").getModel());
        assertEquals(text, service.createCustomer(ADMIN, " " + text + " ", "regular").getName());
        assertThrows(IllegalArgumentException.class, () -> service.createBike(ADMIN, text + "x"));
        assertThrows(IllegalArgumentException.class, () -> service.createCustomer(ADMIN, text + "x", "regular"));
        assertEquals(1, service.getBikes(ADMIN, null, null).size());
        assertEquals(1, service.getCustomers(ADMIN, null, null).size());
    }

    @Test
    void rejectedCreationDoesNotConsumeIds() {
        assertThrows(IllegalArgumentException.class, () -> service.createBike(ADMIN, ""));
        assertThrows(IllegalArgumentException.class, () -> service.createCustomer(ADMIN, "Oleg", "vip"));

        assertEquals(1, service.createBike(ADMIN, "Stels").getId());
        assertEquals(1, service.createCustomer(ADMIN, "Oleg", "regular").getId());
    }

    @Test
    void missingResourcesCauseNotFound() {
        assertThrows(NotFoundException.class, () -> service.getBike(ADMIN, 99));
        assertThrows(NotFoundException.class, () -> service.updateBike(ADMIN, 99, "Stels"));
        assertThrows(NotFoundException.class, () -> service.deleteBike(ADMIN, 99));
        assertThrows(NotFoundException.class, () -> service.getCustomer(ADMIN, 99));
        assertThrows(NotFoundException.class, () -> service.updateCustomer(ADMIN, 99, "Oleg", "regular"));
        assertThrows(NotFoundException.class, () -> service.deleteCustomer(ADMIN, 99));
    }

    @Test
    void updatesBikeWithoutChangingRental() {
        Bike bike = service.createBike(ADMIN, "Stels");
        Customer customer = service.createCustomer(ADMIN, "Oleg", "regular");
        service.rentBike(ADMIN, customer.getId(), bike.getId());

        Bike updated = service.updateBike(ADMIN, bike.getId(), " Trek ");

        assertEquals(bike.getId(), updated.getId());
        assertEquals("Trek", service.getBike(ADMIN, bike.getId()).model());
        assertEquals(Long.valueOf(customer.getId()), updated.getCustomerId());
        assertFalse(updated.isAvailable());
    }

    @Test
    void invalidUpdatePreservesBike() {
        Bike bike = service.createBike(ADMIN, "Stels");

        assertThrows(IllegalArgumentException.class, () -> service.updateBike(ADMIN, bike.getId(), " "));
        assertThrows(IllegalArgumentException.class, () -> service.updateBike(ADMIN, bike.getId(), "x".repeat(101)));
        assertEquals("Stels", service.getBike(ADMIN, bike.getId()).model());
        assertTrue(service.getBike(ADMIN, bike.getId()).available());
    }

    @Test
    void filtersBikesByModelAndAvailability() {
        Bike first = service.createBike(ADMIN, "Stels");
        Bike second = service.createBike(ADMIN, "Stels Pilot");
        service.createBike(ADMIN, "Trek");
        Customer customer = service.createCustomer(ADMIN, "Oleg", "regular");
        Bike rented = service.rentBike(ADMIN, customer.getId(), first.getId());

        assertEquals(List.of(second.getId()), service.getBikes(ADMIN, "Stels", true).stream()
                .map(BikeSummary::id).toList());
        assertEquals(List.of(rented.getId()), service.getBikes(ADMIN, "Stels", false).stream()
                .map(BikeSummary::id).toList());
        assertEquals(2, service.getBikes(ADMIN, "Stels", null).size());
        assertEquals(2, service.getBikes(ADMIN, null, true).size());
        assertTrue(service.getBikes(ADMIN, "Unknown", null).isEmpty());
    }

    @Test
    void deletingResourcesDoesNotReuseIds() {
        Bike bike = service.createBike(ADMIN, "Stels");
        Customer customer = service.createCustomer(ADMIN, "Oleg", "regular");

        service.deleteBike(ADMIN, bike.getId());
        service.deleteCustomer(ADMIN, customer.getId());

        assertTrue(service.getBikes(ADMIN, null, null).isEmpty());
        assertTrue(service.getCustomers(ADMIN, null, null).isEmpty());
        assertThrows(NotFoundException.class, () -> service.getBike(ADMIN, bike.getId()));
        assertThrows(NotFoundException.class, () -> service.getCustomer(ADMIN, customer.getId()));
        assertEquals(2, service.createBike(ADMIN, "Trek").getId());
        assertEquals(2, service.createCustomer(ADMIN, "Anna", "premium").getId());
    }

    @Test
    void changingReturnedListsDoesNotChangeStorage() {
        service.createBike(ADMIN, "Stels");
        service.createCustomer(ADMIN, "Oleg", "regular");

        service.getBikes(ADMIN, null, null).clear();
        service.getCustomers(ADMIN, null, null).clear();

        assertEquals(1, service.getBikes(ADMIN, null, null).size());
        assertEquals(1, service.getCustomers(ADMIN, null, null).size());
    }
}
