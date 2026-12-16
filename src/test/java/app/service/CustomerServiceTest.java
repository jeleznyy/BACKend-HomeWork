package app.service;

import app.model.AccountAccess;
import app.model.Bike;
import app.model.Customer;
import app.repository.InMemoryRentalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CustomerServiceTest {
    private static final AccountAccess ADMIN = new AccountAccess(1, true);

    private RentalService service;

    @BeforeEach
    void setUp() {
        service = new RentalService(new InMemoryRentalRepository());
    }

    @Test
    void createsBothCustomerTypes() {
        Customer regular = service.createCustomer(ADMIN, " Oleg ", "regular");
        Customer premium = service.createCustomer(ADMIN, "Anna", "premium");

        assertEquals("Oleg", service.getCustomer(ADMIN, regular.getId()).getName());
        assertEquals("regular", regular.getType());
        assertEquals(1, regular.getBikeLimit());
        assertEquals("premium", premium.getType());
        assertEquals(3, premium.getBikeLimit());
        assertEquals(2, service.getCustomers(ADMIN, null, null).size());
    }

    @Test
    void rejectsUnknownCustomerTypes() {
        assertThrows(IllegalArgumentException.class, () -> service.createCustomer(ADMIN, "Oleg", null));
        assertThrows(IllegalArgumentException.class, () -> service.createCustomer(ADMIN, "Oleg", ""));
        assertThrows(IllegalArgumentException.class, () -> service.createCustomer(ADMIN, "Oleg", "vip"));
        assertThrows(IllegalArgumentException.class, () -> service.getCustomers(ADMIN, null, "vip"));
        assertTrue(service.getCustomers(ADMIN, null, null).isEmpty());
    }

    @Test
    void filtersCustomersByNameAndType() {
        Customer regular = service.createCustomer(ADMIN, "Anna", "regular");
        service.createCustomer(ADMIN, "Anna Maria", "premium");
        service.createCustomer(ADMIN, "Oleg", "premium");

        assertEquals(List.of(regular), service.getCustomers(ADMIN, "Anna", "regular"));
        assertEquals(2, service.getCustomers(ADMIN, "Anna", null).size());
        assertEquals(2, service.getCustomers(ADMIN, null, "premium").size());
        assertTrue(service.getCustomers(ADMIN, "Unknown", null).isEmpty());
    }

    @Test
    void downgradeIsRejectedUntilExtraBikesAreReturned() {
        Customer customer = service.createCustomer(ADMIN, "Anna", "premium");
        Bike first = service.createBike(ADMIN, "Stels");
        Bike second = service.createBike(ADMIN, "Trek");
        service.rentBike(ADMIN, customer.getId(), first.getId());
        service.rentBike(ADMIN, customer.getId(), second.getId());

        assertThrows(IllegalStateException.class,
                () -> service.updateCustomer(ADMIN, customer.getId(), "Changed", "regular"));
        assertEquals("Anna", service.getCustomer(ADMIN, customer.getId()).getName());
        assertEquals("premium", service.getCustomer(ADMIN, customer.getId()).getType());
        assertEquals(2, service.getBikes(ADMIN, null, false).size());

        service.returnBike(ADMIN, customer.getId(), second.getId());
        Customer updated = service.updateCustomer(ADMIN, customer.getId(), " Anna Maria ", "regular");
        assertEquals(customer.getId(), updated.getId());
        assertEquals("Anna Maria", service.getCustomer(ADMIN, customer.getId()).getName());
        assertEquals("regular", service.getCustomer(ADMIN, customer.getId()).getType());
        assertEquals(Long.valueOf(customer.getId()), service.getBike(ADMIN, first.getId()).customerId());
    }

    @Test
    void upgradeAllowsAdditionalRental() {
        Customer customer = service.createCustomer(ADMIN, "Oleg", "regular");
        Bike first = service.createBike(ADMIN, "Stels");
        Bike second = service.createBike(ADMIN, "Trek");
        service.rentBike(ADMIN, customer.getId(), first.getId());

        service.updateCustomer(ADMIN, customer.getId(), "Oleg", "premium");
        service.rentBike(ADMIN, customer.getId(), second.getId());

        assertEquals(2, service.getBikes(ADMIN, null, false).size());
        assertEquals("premium", service.getCustomer(ADMIN, customer.getId()).getType());
    }

    @Test
    void invalidUpdatePreservesCustomer() {
        Customer customer = service.createCustomer(ADMIN, "Oleg", "regular");

        assertThrows(IllegalArgumentException.class, () -> service.updateCustomer(ADMIN, customer.getId(), " ", "premium"));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateCustomer(ADMIN, customer.getId(), "x".repeat(101), "premium"));
        assertThrows(IllegalArgumentException.class, () -> service.updateCustomer(ADMIN, customer.getId(), "Changed", "vip"));
        assertEquals("Oleg", service.getCustomer(ADMIN, customer.getId()).getName());
        assertEquals("regular", service.getCustomer(ADMIN, customer.getId()).getType());
    }
}
