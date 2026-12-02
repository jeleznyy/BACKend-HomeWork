package app.repository;

import app.model.Bike;
import app.model.BikeWithCustomer;
import app.model.Customer;

import java.util.List;

public interface RentalRepository {
    Bike createBike(String model);
    Bike findBike(long id);
    Bike findBikeForUpdate(long id);
    List<Bike> findBikes(String model, Boolean available);
    List<BikeWithCustomer> findBikesWithCustomers(String model, Boolean available);
    void saveBike(Bike bike);
    void deleteBike(long id);

    Customer createCustomer(String name, String type);
    Customer findCustomer(long id);
    Customer findCustomerForUpdate(long id);
    List<Customer> findCustomers(String name, String type);
    void saveCustomer(Customer customer);
    void deleteCustomer(long id);

    long countRentedBikes(long customerId);
}
