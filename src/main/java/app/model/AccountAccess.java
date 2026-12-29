package app.model;

public record AccountAccess(long userId, boolean admin) {
    public Long ownerFilter() {
        return admin ? null : userId;
    }
}
