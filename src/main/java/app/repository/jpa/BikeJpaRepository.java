package app.repository.jpa;

import app.model.Bike;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

interface BikeJpaRepository extends JpaRepository<BikeEntity, Long> {
    String BIKE_FILTER = """
            where locate(coalesce(:model, ''), b.model) > 0
              and (cast(:available as Boolean) is null
                   or (:available = true and b.customer is null)
                   or (:available = false and b.customer is not null))
            order by b.id
            """;

    @Query("select new app.model.Bike(b.id, b.model, b.customer.id) from BikeEntity b " + BIKE_FILTER)
    List<Bike> findBikes(@Param("model") String model, @Param("available") Boolean available);

    @Query("select b from BikeEntity b left join fetch b.customer " + BIKE_FILTER)
    List<BikeEntity> findWithCustomers(@Param("model") String model, @Param("available") Boolean available);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from BikeEntity b where b.id = :id")
    Optional<BikeEntity> findForUpdate(@Param("id") long id);

    long countByCustomer_Id(long customerId);
}
