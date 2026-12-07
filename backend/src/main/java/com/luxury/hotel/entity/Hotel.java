package com.luxury.hotel.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "hotels")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Hotel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "hotel_id")
    private Long hotelId;

    @Column(name = "hotel_name", nullable = false, length = 100)
    private String hotelName;

    @Column(name = "hotel_name_zh", length = 100)
    private String hotelNameZh;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "description_zh", columnDefinition = "TEXT")
    private String descriptionZh;

    @Column(nullable = false, length = 255)
    private String address;

    @Column(name = "address_zh", length = 255)
    private String addressZh;

    @Column(nullable = false, length = 100)
    private String city;

    @Column(name = "city_zh", length = 100)
    private String cityZh;

    @Column(nullable = false, length = 100)
    private String country;

    @Column(name = "country_zh", length = 100)
    private String countryZh;

    @Column(name = "star_rating")
    private Double starRating;

    @Column(name = "contact_number", length = 20)
    private String contactNumber;

    @Column(length = 100)
    private String email;

    @Column(length = 255)
    private String image;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        if (starRating == null) {
            starRating = 5.0;
        }
    }
}
