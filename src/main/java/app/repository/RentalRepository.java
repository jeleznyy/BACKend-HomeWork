package app.repository;

import app.model.Bike;
import app.model.BikeSummary;
import app.model.BikeWithCustomer;
import app.model.Customer;

import java.util.List;

public interface RentalRepository {
    Bike createBike(String model);
    BikeSummary findBike(long id, Long ownerId);
    Bike findBikeForUpdate(long id);
    List<BikeSummary> findBikes(String model, Boolean available, Long ownerId);
    List<BikeWithCustomer> findBikesWithCustomers(String model, Boolean available, Long ownerId);
    void saveBike(Bike bike);
    void deleteBike(long id);

    Customer createCustomer(String name, String type, long ownerId);
    Customer findCustomer(long id, Long ownerId);
    Customer findCustomerForUpdate(long id, Long ownerId);
    List<Customer> findCustomers(String name, String type, Long ownerId);
    void saveCustomer(Customer customer);
    void deleteCustomer(long id);

    long countRentedBikes(long customerId);
}
