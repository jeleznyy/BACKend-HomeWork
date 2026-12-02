package app.model;

import java.time.Instant;

/** rentedAt равен null для свободного велосипеда или выдачи с неизвестным временем. */
public record BikeWithCustomer(long id, String model, boolean available, Instant rentedAt, Customer customer) {
}
