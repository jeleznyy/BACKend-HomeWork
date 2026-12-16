package app.service;

import app.model.AccountAccess;
import app.model.Bike;
import app.model.BikeSummary;
import app.model.Customer;
import app.repository.InMemoryRentalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RentalServiceTest {
    private static final AccountAccess ADMIN = new AccountAccess(1, true);

    private RentalService service;

    @BeforeEach
    void setUp() {
        service = new RentalService(new InMemoryRentalRepository());
    }

    @Test
    void registersCustomerAndRentsBike() {
        Bike bike = service.createBike(ADMIN, "Stels");

        var rental = service.createCustomerWithRental(ADMIN, " Anna ", "regular", bike.getId());

        assertEquals("Anna", service.getCustomer(ADMIN, rental.customer().getId()).getName());
        assertEquals(bike.getId(), rental.bike().getId());
        assertEquals(Long.valueOf(rental.customer().getId()), service.getBike(ADMIN, bike.getId()).customerId());
    }

    @Test
    void invalidCustomerLeavesBikeAvailable() {
        Bike bike = service.createBike(ADMIN, "Stels");

        assertThrows(IllegalArgumentException.class,
                () -> service.createCustomerWithRental(ADMIN, "Anna", "vip", bike.getId()));

        assertTrue(service.getCustomers(ADMIN, null, null).isEmpty());
        assertTrue(service.getBike(ADMIN, bike.getId()).available());
    }

    @Test
    void rentalAndReturnChangeStoredState() {
        Bike bike = service.createBike(ADMIN, "Stels");
        Customer customer = service.createCustomer(ADMIN, "Oleg", "regular");

        service.rentBike(ADMIN, customer.getId(), bike.getId());
        assertFalse(service.getBike(ADMIN, bike.getId()).available());
        assertEquals(Long.valueOf(customer.getId()), service.getBike(ADMIN, bike.getId()).customerId());

        service.returnBike(ADMIN, customer.getId(), bike.getId());
        assertTrue(service.getBike(ADMIN, bike.getId()).available());
        assertNull(service.getBike(ADMIN, bike.getId()).customerId());
    }

    @Test
    void regularCustomerCanRentAgainAfterReturn() {
        Customer customer = service.createCustomer(ADMIN, "Oleg", "regular");
        Bike first = service.createBike(ADMIN, "Stels");
        Bike second = service.createBike(ADMIN, "Trek");
        service.rentBike(ADMIN, customer.getId(), first.getId());

        assertThrows(IllegalStateException.class, () -> service.rentBike(ADMIN, customer.getId(), second.getId()));
        assertTrue(service.getBike(ADMIN, second.getId()).available());

        service.returnBike(ADMIN, customer.getId(), first.getId());
        service.rentBike(ADMIN, customer.getId(), second.getId());
        assertFalse(service.getBike(ADMIN, second.getId()).available());
        assertTrue(service.getBike(ADMIN, first.getId()).available());
    }

    @Test
    void premiumCustomerCannotRentFourthBike() {
        Customer customer = service.createCustomer(ADMIN, "Anna", "premium");
        Bike first = service.createBike(ADMIN, "First");
        Bike second = service.createBike(ADMIN, "Second");
        Bike third = service.createBike(ADMIN, "Third");
        Bike fourth = service.createBike(ADMIN, "Fourth");
        service.rentBike(ADMIN, customer.getId(), first.getId());
        service.rentBike(ADMIN, customer.getId(), second.getId());
        service.rentBike(ADMIN, customer.getId(), third.getId());

        assertThrows(IllegalStateException.class, () -> service.rentBike(ADMIN, customer.getId(), fourth.getId()));
        assertEquals(3, service.getBikes(ADMIN, null, false).size());
        assertTrue(service.getBike(ADMIN, fourth.getId()).available());
    }

    @Test
    void occupiedBikeCannotBeRentedAgain() {
        Customer first = service.createCustomer(ADMIN, "Oleg", "regular");
        Customer second = service.createCustomer(ADMIN, "Anna", "premium");
        Bike bike = service.createBike(ADMIN, "Stels");
        service.rentBike(ADMIN, first.getId(), bike.getId());

        assertThrows(IllegalStateException.class, () -> service.rentBike(ADMIN, first.getId(), bike.getId()));
        assertThrows(IllegalStateException.class, () -> service.rentBike(ADMIN, second.getId(), bike.getId()));
        assertEquals(Long.valueOf(first.getId()), service.getBike(ADMIN, bike.getId()).customerId());
    }

    @Test
    void anotherCustomerCannotReturnBike() {
        Customer first = service.createCustomer(ADMIN, "Oleg", "regular");
        Customer second = service.createCustomer(ADMIN, "Anna", "premium");
        Bike bike = service.createBike(ADMIN, "Stels");
        service.rentBike(ADMIN, first.getId(), bike.getId());

        assertThrows(IllegalStateException.class, () -> service.returnBike(ADMIN, second.getId(), bike.getId()));
        assertFalse(service.getBike(ADMIN, bike.getId()).available());
        assertEquals(Long.valueOf(first.getId()), service.getBike(ADMIN, bike.getId()).customerId());
    }

    @Test
    void availableBikeCannotBeReturned() {
        Customer customer = service.createCustomer(ADMIN, "Oleg", "regular");
        Bike bike = service.createBike(ADMIN, "Stels");

        assertThrows(IllegalStateException.class, () -> service.returnBike(ADMIN, customer.getId(), bike.getId()));
        service.rentBike(ADMIN, customer.getId(), bike.getId());
        service.returnBike(ADMIN, customer.getId(), bike.getId());
        assertThrows(IllegalStateException.class, () -> service.returnBike(ADMIN, customer.getId(), bike.getId()));
        assertTrue(service.getBike(ADMIN, bike.getId()).available());
    }

    @Test
    void rentalNeedsExistingBikeAndCustomer() {
        Customer customer = service.createCustomer(ADMIN, "Oleg", "regular");
        Bike bike = service.createBike(ADMIN, "Stels");

        assertThrows(NotFoundException.class, () -> service.rentBike(ADMIN, 99, bike.getId()));
        assertThrows(NotFoundException.class, () -> service.rentBike(ADMIN, customer.getId(), 99));
        assertThrows(NotFoundException.class, () -> service.returnBike(ADMIN, 99, bike.getId()));
        assertThrows(NotFoundException.class, () -> service.returnBike(ADMIN, customer.getId(), 99));
        assertTrue(service.getBike(ADMIN, bike.getId()).available());
    }

    @Test
    void rentedBikeAndItsCustomerCannotBeDeleted() {
        Customer customer = service.createCustomer(ADMIN, "Oleg", "regular");
        Bike bike = service.createBike(ADMIN, "Stels");
        service.rentBike(ADMIN, customer.getId(), bike.getId());

        assertThrows(IllegalStateException.class, () -> service.deleteBike(ADMIN, bike.getId()));
        assertThrows(IllegalStateException.class, () -> service.deleteCustomer(ADMIN, customer.getId()));
        assertEquals(1, service.getBikes(ADMIN, null, null).size());
        assertEquals(1, service.getCustomers(ADMIN, null, null).size());

        service.returnBike(ADMIN, customer.getId(), bike.getId());
        service.deleteBike(ADMIN, bike.getId());
        service.deleteCustomer(ADMIN, customer.getId());
        assertTrue(service.getBikes(ADMIN, null, null).isEmpty());
        assertTrue(service.getCustomers(ADMIN, null, null).isEmpty());
    }

    @Test
    void rentalDoesNotChangeOtherResourcesOrPreviousResponses() {
        Customer customer = service.createCustomer(ADMIN, "Oleg", "regular");
        Bike first = service.createBike(ADMIN, "Stels");
        Bike second = service.createBike(ADMIN, "Trek");
        List<BikeSummary> before = service.getBikes(ADMIN, null, null);

        Bike rented = service.rentBike(ADMIN, customer.getId(), first.getId());
        service.returnBike(ADMIN, customer.getId(), first.getId());

        assertTrue(first.isAvailable());
        assertTrue(before.stream().allMatch(BikeSummary::available));
        assertFalse(rented.isAvailable());
        assertEquals("Trek", service.getBike(ADMIN, second.getId()).model());
        assertTrue(service.getBike(ADMIN, second.getId()).available());
    }

    @Test
    void foreignCustomerCannotBeReadOrChanged() {
        var owner = new AccountAccess(2, false);
        var other = new AccountAccess(3, false);
        Customer customer = service.createCustomer(owner, "Anna", "premium");
        Bike bike = service.createBike(ADMIN, "Trek");
        long id = customer.getId();

        assertThrows(NotFoundException.class, () -> service.getCustomer(other, id));
        assertTrue(service.getCustomers(other, "Anna", "premium").isEmpty());
        assertThrows(NotFoundException.class, () -> service.updateCustomer(other, id, "Changed", "regular"));
        assertThrows(NotFoundException.class, () -> service.deleteCustomer(other, id));
        assertThrows(NotFoundException.class, () -> service.rentBike(other, id, bike.getId()));
        assertTrue(service.getBike(other, bike.getId()).available());

        service.rentBike(owner, id, bike.getId());
        assertThrows(NotFoundException.class, () -> service.returnBike(other, id, bike.getId()));
        assertEquals(customer, service.getCustomer(owner, id));
        assertEquals(Long.valueOf(id), service.getBike(owner, bike.getId()).customerId());
        assertEquals(Long.valueOf(id), service.getBike(ADMIN, bike.getId()).customerId());
        assertNull(service.getBike(other, bike.getId()).customerId());
        assertFalse(service.getBike(other, bike.getId()).available());

        service.returnBike(ADMIN, id, bike.getId());
        assertTrue(service.getBike(owner, bike.getId()).available());
    }

    @Test
    void userCannotChangeFleet() {
        var user = new AccountAccess(2, false);
        Bike bike = service.createBike(ADMIN, "Stels");

        assertThrows(AccessDeniedException.class, () -> service.createBike(user, "Trek"));
        assertThrows(AccessDeniedException.class, () -> service.updateBike(user, bike.getId(), "Changed"));
        assertThrows(AccessDeniedException.class, () -> service.deleteBike(user, bike.getId()));

        assertEquals(List.of(new BikeSummary(bike.getId(), "Stels", null, true)),
                service.getBikes(user, null, null));
    }
}
