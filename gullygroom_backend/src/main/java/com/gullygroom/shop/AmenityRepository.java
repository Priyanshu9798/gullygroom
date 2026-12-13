package com.gullygroom.shop;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link Amenity} master catalogue items.
 */
public interface AmenityRepository extends JpaRepository<Amenity, Long> {

    List<Amenity> findByActiveTrueOrderByNameAsc();

    List<Amenity> findByIdInAndActiveTrue(Collection<Long> ids);

    Optional<Amenity> findByCode(String code);
}
