package com.luxury.hotel.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 酒店维度的可订房汇总：针对指定的住宿日期与人数，给出总房数、
 * 可订房数以及每间房不可订的具体原因。
 */
public class HotelAvailabilityDTO {

    private Long hotelId;
    private LocalDate checkIn;
    private LocalDate checkOut;
    private int guestCount;
    private int totalRooms;
    private int availableRooms;
    private List<RoomAvailabilityDTO> rooms = new ArrayList<>();

    public Long getHotelId() {
        return hotelId;
    }

    public void setHotelId(Long hotelId) {
        this.hotelId = hotelId;
    }

    public LocalDate getCheckIn() {
        return checkIn;
    }

    public void setCheckIn(LocalDate checkIn) {
        this.checkIn = checkIn;
    }

    public LocalDate getCheckOut() {
        return checkOut;
    }

    public void setCheckOut(LocalDate checkOut) {
        this.checkOut = checkOut;
    }

    public int getGuestCount() {
        return guestCount;
    }

    public void setGuestCount(int guestCount) {
        this.guestCount = guestCount;
    }

    public int getTotalRooms() {
        return totalRooms;
    }

    public void setTotalRooms(int totalRooms) {
        this.totalRooms = totalRooms;
    }

    public int getAvailableRooms() {
        return availableRooms;
    }

    public void setAvailableRooms(int availableRooms) {
        this.availableRooms = availableRooms;
    }

    public List<RoomAvailabilityDTO> getRooms() {
        return rooms;
    }

    public void setRooms(List<RoomAvailabilityDTO> rooms) {
        this.rooms = rooms == null ? new ArrayList<>() : rooms;
    }
}
