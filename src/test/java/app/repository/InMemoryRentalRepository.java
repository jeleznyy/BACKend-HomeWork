package app.repository;

import app.model.Bike;
import app.model.BikeSummary;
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
    private final Map<Long, Long> owners = new HashMap<>();
    private long nextBikeId = 1;
    private long nextCustomerId = 1;

    @Override
    public Bike createBike(String model) {
        Bike bike = new Bike(nextBikeId++, model);
        saveBike(bike);
        return bike;
    }

    @Override
    public BikeSummary findBike(long id, Long ownerId) {
        Bike bike = bikes.get(id);
        return bike == null ? null : toSummary(bike, ownerId);
    }

    @Override
    public Bike findBikeForUpdate(long id) {
        return bikes.get(id);
    }

    @Override
    public List<BikeSummary> findBikes(String model, Boolean available, Long ownerId) {
        return matchingBikes(model, available).stream()
                .map(bike -> toSummary(bike, ownerId))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private BikeSummary toSummary(Bike bike, Long ownerId) {
        Long customerId = visibleTo(bike.getCustomerId(), ownerId) ? bike.getCustomerId() : null;
        return new BikeSummary(bike.getId(), bike.getModel(), customerId, bike.isAvailable());
    }

    private List<Bike> matchingBikes(String model, Boolean available) {
        return bikes.values().stream()
                .filter(bike -> model == null || bike.getModel().contains(model))
                .filter(bike -> available == null || bike.isAvailable() == available)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    @Override
    public List<BikeWithCustomer> findBikesWithCustomers(String model, Boolean available, Long ownerId) {
        List<BikeWithCustomer> result = new ArrayList<>();
        for (Bike bike : matchingBikes(model, available)) {
            Customer customer = visibleTo(bike.getCustomerId(), ownerId) ? customers.get(bike.getCustomerId()) : null;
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
    public Customer createCustomer(String name, String type, long ownerId) {
        Customer customer = Customer.of(nextCustomerId++, name, type);
        owners.put(customer.getId(), ownerId);
        saveCustomer(customer);
        return customer;
    }

    @Override
    public Customer findCustomer(long id, Long ownerId) {
        return visibleTo(id, ownerId) ? customers.get(id) : null;
    }

    @Override
    public Customer findCustomerForUpdate(long id, Long ownerId) {
        return findCustomer(id, ownerId);
    }

    @Override
    public List<Customer> findCustomers(String name, String type, Long ownerId) {
        return customers.values().stream()
                .filter(customer -> visibleTo(customer.getId(), ownerId))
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
        owners.remove(id);
    }

    private boolean visibleTo(Long customerId, Long ownerId) {
        return ownerId == null || ownerId.equals(owners.get(customerId));
    }

    @Override
    public long countRentedBikes(long customerId) {
        return bikes.values().stream()
                .filter(bike -> Long.valueOf(customerId).equals(bike.getCustomerId()))
                .count();
    }
}
