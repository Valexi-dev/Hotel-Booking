package com.luxury.hotel.service.impl;

import com.luxury.hotel.entity.Favorite;
import com.luxury.hotel.entity.Hotel;
import com.luxury.hotel.entity.User;
import com.luxury.hotel.exception.ResourceNotFoundException;
import com.luxury.hotel.repository.FavoriteRepository;
import com.luxury.hotel.repository.HotelRepository;
import com.luxury.hotel.repository.UserRepository;
import com.luxury.hotel.service.FavoriteService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
@RequiredArgsConstructor
public class FavoriteServiceImpl implements FavoriteService {

    private final FavoriteRepository favoriteRepository;
    private final UserRepository userRepository;
    private final HotelRepository hotelRepository;

    @Override
    @Transactional(readOnly = true)
    public List<Long> getFavoriteHotelIds(String email) {
        return favoriteRepository.findHotelIdsByUserEmail(email);
    }

    @Override
    @Transactional
    public void addFavorite(String email, Long hotelId) {
        if (favoriteRepository.existsByUserEmailAndHotelHotelId(email, hotelId)) {
            return;
        }
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + email));
        Hotel hotel = hotelRepository.findById(hotelId)
                .orElseThrow(() -> new ResourceNotFoundException("Hotel not found with id: " + hotelId));
        favoriteRepository.save(Favorite.builder().user(user).hotel(hotel).build());
    }

    @Override
    @Transactional
    public void removeFavorite(String email, Long hotelId) {
        favoriteRepository.findByUserEmailAndHotelHotelId(email, hotelId)
                .ifPresent(favoriteRepository::delete);
    }
}
