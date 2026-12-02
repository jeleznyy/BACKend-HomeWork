package app.repository.jpa;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

interface CustomerJpaRepository extends JpaRepository<CustomerEntity, Long> {
    @Query("""
            select c from CustomerEntity c
            where locate(coalesce(:name, ''), c.name) > 0
              and c.type = coalesce(:type, c.type)
            order by c.id
            """)
    List<CustomerEntity> findMatching(@Param("name") String name, @Param("type") String type);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CustomerEntity c where c.id = :id")
    Optional<CustomerEntity> findForUpdate(@Param("id") long id);
}
