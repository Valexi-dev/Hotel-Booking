package com.luxury.hotel.service;

import java.util.List;

public interface FavoriteService {
    List<Long> getFavoriteHotelIds(String email);

    void addFavorite(String email, Long hotelId);

    void removeFavorite(String email, Long hotelId);
}
