package com.luxury.hotel.controller;

import com.luxury.hotel.service.FavoriteService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/favorites")
@RequiredArgsConstructor
public class FavoriteController {

    private final FavoriteService favoriteService;

    @GetMapping
    public ResponseEntity<List<Long>> getFavorites(Authentication authentication) {
        return ResponseEntity.ok(favoriteService.getFavoriteHotelIds(authentication.getName()));
    }

    @PostMapping("/{hotelId}")
    public ResponseEntity<Void> addFavorite(Authentication authentication, @PathVariable Long hotelId) {
        favoriteService.addFavorite(authentication.getName(), hotelId);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/{hotelId}")
    public ResponseEntity<Void> removeFavorite(Authentication authentication, @PathVariable Long hotelId) {
        favoriteService.removeFavorite(authentication.getName(), hotelId);
        return ResponseEntity.noContent().build();
    }
}
