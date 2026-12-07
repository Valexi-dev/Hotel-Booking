package com.luxury.hotel.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HotelDTO {
    private Long hotelId;
    private String hotelName;
    private String hotelNameZh;
    private String description;
    private String descriptionZh;
    private String address;
    private String addressZh;
    private String city;
    private String cityZh;
    private String country;
    private String countryZh;
    private Double starRating;
    private String contactNumber;
    private String email;
    private String image;
    private BigDecimal minPrice;
    private LocalDateTime createdAt;
}
