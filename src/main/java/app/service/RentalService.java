package app.service;

import app.model.AccountAccess;
import app.model.Bike;
import app.model.BikeSummary;
import app.model.BikeWithCustomer;
import app.model.Customer;
import app.repository.RentalRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class RentalService {
    private final RentalRepository repository;

    public RentalService(RentalRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public Bike createBike(AccountAccess access, String model) {
        requireAdmin(access);
        return repository.createBike(checkText(model, "model"));
    }

    public BikeSummary getBike(AccountAccess access, long id) {
        BikeSummary bike = repository.findBike(id, access.ownerFilter());
        if (bike == null) {
            throw new NotFoundException("Велосипед не найден");
        }
        return bike;
    }

    public List<BikeSummary> getBikes(AccountAccess access, String model, Boolean available) {
        return repository.findBikes(model, available, access.ownerFilter());
    }

    public List<BikeWithCustomer> getBikesWithCustomers(AccountAccess access, String model, Boolean available) {
        return repository.findBikesWithCustomers(model, available, access.ownerFilter());
    }

    @Transactional
    public Bike updateBike(AccountAccess access, long id, String model) {
        requireAdmin(access);
        Bike bike = requireBike(repository.findBikeForUpdate(id));
        Bike updated = bike.withModel(checkText(model, "model"));
        repository.saveBike(updated);
        return updated;
    }

    @Transactional
    public void deleteBike(AccountAccess access, long id) {
        requireAdmin(access);
        Bike bike = requireBike(repository.findBikeForUpdate(id));
        if (!bike.isAvailable()) {
            throw new ConflictException("Нельзя удалить велосипед, пока он в прокате");
        }
        repository.deleteBike(id);
    }

    @Transactional
    public Customer createCustomer(AccountAccess access, String name, String type) {
        return repository.createCustomer(checkText(name, "name"), checkType(type), access.userId());
    }

    @Transactional
    public RentalReceipt createCustomerWithRental(AccountAccess access, String name, String type, long bikeId) {
        Customer customer = createCustomer(access, name, type);
        Bike bike = rentBike(access, customer.getId(), bikeId);
        return new RentalReceipt(customer, bike);
    }

    public record RentalReceipt(Customer customer, Bike bike) {
    }

    public Customer getCustomer(AccountAccess access, long id) {
        return requireCustomer(repository.findCustomer(id, access.ownerFilter()));
    }

    public List<Customer> getCustomers(AccountAccess access, String name, String type) {
        if (type != null) {
            checkType(type);
        }
        return repository.findCustomers(name, type, access.ownerFilter());
    }

    @Transactional
    public Customer updateCustomer(AccountAccess access, long id, String name, String type) {
        requireCustomer(repository.findCustomerForUpdate(id, access.ownerFilter()));
        Customer customer = Customer.of(id, checkText(name, "name"), checkType(type));
        if (repository.countRentedBikes(id) > customer.getBikeLimit()) {
            throw new ConflictException("Сначала верните лишние велосипеды, затем меняйте тариф");
        }
        repository.saveCustomer(customer);
        return customer;
    }

    @Transactional
    public void deleteCustomer(AccountAccess access, long id) {
        requireCustomer(repository.findCustomerForUpdate(id, access.ownerFilter()));
        if (repository.countRentedBikes(id) > 0) {
            throw new ConflictException("Нельзя удалить клиента, пока он не вернул велосипеды");
        }
        repository.deleteCustomer(id);
    }

    @Transactional
    public Bike rentBike(AccountAccess access, long customerId, long bikeId) {
        Customer customer = requireCustomer(repository.findCustomerForUpdate(customerId, access.ownerFilter()));
        Bike bike = requireBike(repository.findBikeForUpdate(bikeId));
        if (!bike.isAvailable()) {
            throw new ConflictException("Велосипед уже выдан");
        }
        if (repository.countRentedBikes(customerId) >= customer.getBikeLimit()) {
            throw new ConflictException("Достигнут лимит велосипедов для этого тарифа");
        }
        Bike rented = bike.rentTo(customerId);
        repository.saveBike(rented);
        return rented;
    }

    @Transactional
    public Bike returnBike(AccountAccess access, long customerId, long bikeId) {
        requireCustomer(repository.findCustomerForUpdate(customerId, access.ownerFilter()));
        Bike bike = requireBike(repository.findBikeForUpdate(bikeId));
        if (bike.isAvailable()) {
            throw new ConflictException("Этот велосипед уже находится в пункте проката");
        }
        if (bike.getCustomerId() != customerId) {
            throw new ConflictException("Велосипед выдан другому клиенту");
        }
        Bike returned = bike.returnToShop();
        repository.saveBike(returned);
        return returned;
    }

    private void requireAdmin(AccountAccess access) {
        if (!access.admin()) {
            throw new AccessDeniedException("Недостаточно прав");
        }
    }

    private Bike requireBike(Bike bike) {
        if (bike == null) {
            throw new NotFoundException("Велосипед не найден");
        }
        return bike;
    }

    private Customer requireCustomer(Customer customer) {
        if (customer == null) {
            throw new NotFoundException("Клиент не найден");
        }
        return customer;
    }

    private String checkType(String type) {
        if (!"regular".equals(type) && !"premium".equals(type)) {
            throw new IllegalArgumentException("type должен быть regular или premium");
        }
        return type;
    }

    private String checkText(String text, String field) {
        if (text != null && text.indexOf('\0') >= 0) {
            throw new IllegalArgumentException(field + ": нулевой символ недопустим");
        }
        String normalized = text == null ? "" : text.trim();
        if (normalized.isBlank() || normalized.length() > 100) {
            throw new IllegalArgumentException(field + ": нужна непустая строка до 100 символов");
        }
        return normalized;
    }
}
