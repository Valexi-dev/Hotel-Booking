package com.luxury.hotel.repository;

import com.luxury.hotel.entity.Favorite;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface FavoriteRepository extends JpaRepository<Favorite, Long> {

    @Query("select f.hotel.hotelId from Favorite f where f.user.email = :email order by f.createdAt desc")
    List<Long> findHotelIdsByUserEmail(@Param("email") String email);

    boolean existsByUserEmailAndHotelHotelId(String email, Long hotelId);

    Optional<Favorite> findByUserEmailAndHotelHotelId(String email, Long hotelId);
}
