package app.repository.jpa;

import app.model.AccountInfo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AccountJpaRepository extends JpaRepository<AccountEntity, Long> {
    Optional<AccountEntity> findByUsername(String username);

    Optional<AccountInfo> findInfoByUsername(String username);

    boolean existsByUsernameAndPasswordHashIsNull(String username);

    @Modifying
    @Query(value = """
            INSERT INTO accounts (username, password_hash, role)
            VALUES (:username, :passwordHash, 'USER')
            ON CONFLICT (username) DO NOTHING
            """, nativeQuery = true)
    int registerUser(@Param("username") String username, @Param("passwordHash") String passwordHash);

    @Modifying
    @Query("""
            UPDATE AccountEntity account
            SET account.passwordHash = :passwordHash
            WHERE account.username = 'admin' AND account.passwordHash IS NULL
            """)
    int activateAdmin(@Param("passwordHash") String passwordHash);
}
