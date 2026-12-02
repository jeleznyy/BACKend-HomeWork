package app.repository;

import app.model.Bike;
import app.model.BikeWithCustomer;
import app.model.Customer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class InMemoryRentalRepository implements RentalRepository {
    private final Map<Long, Bike> bikes = new HashMap<>();
    private final Map<Long, Customer> customers = new HashMap<>();
    private long nextBikeId = 1;
    private long nextCustomerId = 1;

    @Override
    public Bike createBike(String model) {
        Bike bike = new Bike(nextBikeId++, model);
        saveBike(bike);
        return bike;
    }

    @Override
    public Bike findBike(long id) {
        return bikes.get(id);
    }

    @Override
    public Bike findBikeForUpdate(long id) {
        return findBike(id);
    }

    @Override
    public List<Bike> findBikes(String model, Boolean available) {
        return bikes.values().stream()
                .filter(bike -> model == null || bike.getModel().contains(model))
                .filter(bike -> available == null || bike.isAvailable() == available)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    @Override
    public List<BikeWithCustomer> findBikesWithCustomers(String model, Boolean available) {
        List<BikeWithCustomer> result = new ArrayList<>();
        for (Bike bike : findBikes(model, available)) {
            Customer customer = customers.get(bike.getCustomerId());
            result.add(new BikeWithCustomer(bike.getId(), bike.getModel(), bike.isAvailable(), null, customer));
        }
        return result;
    }

    @Override
    public void saveBike(Bike bike) {
        bikes.put(bike.getId(), bike);
    }

    @Override
    public void deleteBike(long id) {
        bikes.remove(id);
    }

    @Override
    public Customer createCustomer(String name, String type) {
        Customer customer = Customer.of(nextCustomerId++, name, type);
        saveCustomer(customer);
        return customer;
    }

    @Override
    public Customer findCustomer(long id) {
        return customers.get(id);
    }

    @Override
    public Customer findCustomerForUpdate(long id) {
        return findCustomer(id);
    }

    @Override
    public List<Customer> findCustomers(String name, String type) {
        return customers.values().stream()
                .filter(customer -> name == null || customer.getName().contains(name))
                .filter(customer -> type == null || customer.getType().equals(type))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    @Override
    public void saveCustomer(Customer customer) {
        customers.put(customer.getId(), customer);
    }

    @Override
    public void deleteCustomer(long id) {
        customers.remove(id);
    }

    @Override
    public long countRentedBikes(long customerId) {
        return bikes.values().stream()
                .filter(bike -> Long.valueOf(customerId).equals(bike.getCustomerId()))
                .count();
    }
}
