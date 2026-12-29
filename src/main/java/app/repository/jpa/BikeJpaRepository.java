package app.repository.jpa;

import app.model.BikeSummary;
import app.model.BikeWithCustomer;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

interface BikeJpaRepository extends JpaRepository<BikeEntity, Long> {
    String VISIBLE_CUSTOMER = """
            from BikeEntity b
            left join b.customer c on c.ownerId = coalesce(:ownerId, c.ownerId)
            """;

    String BIKE_SUMMARY = """
            select new app.model.BikeSummary(b.id, b.model, c.id, b.customer is null)
            """ + VISIBLE_CUSTOMER;

    String BIKE_FILTER = """
            where locate(coalesce(:model, ''), b.model) > 0
              and (cast(:available as Boolean) is null
                   or (:available = true and b.customer is null)
                   or (:available = false and b.customer is not null))
            order by b.id
            """;

    @Query(BIKE_SUMMARY + "where b.id = :id")
    Optional<BikeSummary> findBike(@Param("id") long id, @Param("ownerId") Long ownerId);

    @Query(BIKE_SUMMARY + BIKE_FILTER)
    List<BikeSummary> findBikes(@Param("model") String model, @Param("available") Boolean available,
                                @Param("ownerId") Long ownerId);

    @Query("""
            select new app.model.BikeWithCustomer(b.id, b.model, b.customer is null,
                case when c.id is not null then b.rentedAt else null end, c.id, c.name, c.type)
            """ + VISIBLE_CUSTOMER + BIKE_FILTER)
    List<BikeWithCustomer> findWithCustomers(@Param("model") String model, @Param("available") Boolean available,
                                             @Param("ownerId") Long ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from BikeEntity b where b.id = :id")
    Optional<BikeEntity> findForUpdate(@Param("id") long id);

    long countByCustomer_Id(long customerId);
}
