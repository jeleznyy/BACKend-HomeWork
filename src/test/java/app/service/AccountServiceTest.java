package app.service;

import app.model.AccountAccess;
import app.model.AccountRole;
import app.repository.jpa.AccountEntity;
import app.repository.jpa.AccountJpaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AccountServiceTest {
    private final AccountJpaRepository accounts = mock(AccountJpaRepository.class);
    private final PasswordEncoder passwords = mock(PasswordEncoder.class);
    private final AccountService service = new AccountService(accounts, passwords);

    @Test
    void registersNormalizedUsernameWithEncodedPassword() {
        AccountEntity registered = mock(AccountEntity.class);
        when(passwords.encode("test-password")).thenReturn("hash");
        when(accounts.registerUser("rider", "hash")).thenReturn(1);
        when(accounts.findByUsername("rider")).thenReturn(Optional.of(registered));

        assertSame(registered, service.register("Rider", "test-password"));
    }

    @Test
    void rejectsAnotherRegistrationOfTheSameUsername() {
        when(passwords.encode("test-password")).thenReturn("hash");
        when(accounts.registerUser("rider", "hash")).thenReturn(0);

        assertThrows(IllegalStateException.class, () -> service.register("RIDER", "test-password"));
    }

    @Test
    void authenticatesAccountUsingStoredIdAndRole() {
        AccountEntity account = mock(AccountEntity.class);
        when(account.getId()).thenReturn(42L);
        when(account.getUsername()).thenReturn("admin");
        when(account.getPasswordHash()).thenReturn("hash");
        when(account.getRole()).thenReturn(AccountRole.ADMIN);
        when(accounts.findByUsername("admin")).thenReturn(Optional.of(account));

        var principal = service.loadUserByUsername("Admin");

        assertEquals(new AccountAccess(42, true), principal.access());
        assertEquals(AccountRole.ADMIN, principal.role());
        assertEquals("hash", principal.getPassword());
    }

    @Test
    void leavesReservedAdminInaccessibleUntilConfigured() {
        AccountEntity reservedAdmin = mock(AccountEntity.class);
        when(accounts.findByUsername("admin")).thenReturn(Optional.of(reservedAdmin));

        service.activateAdmin("");

        assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername("admin"));
        verifyNoInteractions(passwords);
    }

    @Test
    void activatesReservedAdminWithEncodedPassword() {
        when(accounts.existsByUsernameAndPasswordHashIsNull("admin")).thenReturn(true);
        when(passwords.encode("admin-password")).thenReturn("admin-hash");

        service.activateAdmin("admin-password");

        verify(accounts).activateAdmin("admin-hash");
    }

    @Test
    void preservesExistingAdminPasswordOnRestart() {
        when(accounts.existsByUsernameAndPasswordHashIsNull("admin")).thenReturn(false);

        service.activateAdmin("other-password");

        verifyNoInteractions(passwords);
    }
}
