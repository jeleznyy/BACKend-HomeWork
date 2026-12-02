package app.model;

public class Bike {
    private final long id;
    private final String model;
    private final Long customerId;

    public Bike(long id, String model) {
        this(id, model, null);
    }

    public Bike(long id, String model, Long customerId) {
        this.id = id;
        this.model = model;
        this.customerId = customerId;
    }

    public long getId() {
        return id;
    }

    public String getModel() {
        return model;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public boolean isAvailable() {
        return customerId == null;
    }

    public Bike withModel(String model) {
        return new Bike(id, model, customerId);
    }

    public Bike rentTo(long customerId) {
        return new Bike(id, model, customerId);
    }

    public Bike returnToShop() {
        return new Bike(id, model, null);
    }
}
