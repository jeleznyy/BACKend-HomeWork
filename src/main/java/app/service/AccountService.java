package app.service;

import app.repository.jpa.AccountEntity;
import app.repository.jpa.AccountJpaRepository;
import app.security.AccountPrincipal;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class AccountService implements UserDetailsService {
    private final AccountJpaRepository accounts;
    private final PasswordEncoder passwords;

    public AccountService(AccountJpaRepository accounts, PasswordEncoder passwords) {
        this.accounts = accounts;
        this.passwords = passwords;
    }

    @Transactional
    public AccountEntity register(String username, String password) {
        String normalized = normalize(username);
        if (accounts.registerUser(normalized, passwords.encode(password)) == 0) {
            throw new IllegalStateException("Имя пользователя уже занято");
        }
        return accounts.findByUsername(normalized).orElseThrow();
    }

    @Override
    @Transactional(readOnly = true)
    public AccountPrincipal loadUserByUsername(String username) {
        return accounts.findByUsername(normalize(username))
                .filter(account -> account.getPasswordHash() != null)
                .map(account -> new AccountPrincipal(
                        account.getId(), account.getUsername(), account.getPasswordHash(), account.getRole()))
                .orElseThrow(() -> new UsernameNotFoundException("Учётная запись недоступна"));
    }

    @Transactional
    public void activateAdmin(String password) {
        if (password.isEmpty() || !accounts.existsByUsernameAndPasswordHashIsNull("admin")) {
            return;
        }
        if (password.isBlank() || password.length() < 8 || password.length() > 128) {
            throw new IllegalArgumentException("Пароль APP_ADMIN_PASSWORD должен содержать от 8 до 128 символов");
        }
        accounts.activateAdmin(passwords.encode(password));
    }

    private String normalize(String username) {
        return username.toLowerCase(Locale.ROOT);
    }
}
