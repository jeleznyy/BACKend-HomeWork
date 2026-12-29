package app.security;

import app.model.AccountAccess;
import app.model.AccountRole;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.util.List;

public final class AccountPrincipal extends User {
    private final AccountAccess access;
    private final AccountRole role;

    public AccountPrincipal(long id, String username, String passwordHash, AccountRole role) {
        super(username, passwordHash, List.of(new SimpleGrantedAuthority("ROLE_" + role.name())));
        this.access = new AccountAccess(id, role == AccountRole.ADMIN);
        this.role = role;
    }

    public AccountAccess access() {
        return access;
    }

    public AccountRole role() {
        return role;
    }
}
