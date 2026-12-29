package app.model;

import java.time.Instant;

public record BikeWithCustomer(long id, String model, boolean available, Instant rentedAt, Customer customer) {
    public BikeWithCustomer(long id, String model, boolean available, Instant rentedAt,
                            Long customerId, String name, String type) {
        this(id, model, available, rentedAt, customerId == null ? null : Customer.of(customerId, name, type));
    }
}
