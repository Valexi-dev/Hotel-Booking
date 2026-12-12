package com.luxury.hotel.dto;

/**
 * 单间房在指定酒店/日期/人数下的可订结果。
 * reason 为空表示可订，否则取值 MAINTENANCE（维修）、CAPACITY（人数超限）或 BOOKED（已被占用）。
 */
public class RoomAvailabilityDTO {

    private Long roomId;
    private String roomNumber;
    private Integer capacity;
    private boolean available;
    private String reason;

    public Long getRoomId() {
        return roomId;
    }

    public void setRoomId(Long roomId) {
        this.roomId = roomId;
    }

    public String getRoomNumber() {
        return roomNumber;
    }

    public void setRoomNumber(String roomNumber) {
        this.roomNumber = roomNumber;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public void setCapacity(Integer capacity) {
        this.capacity = capacity;
    }

    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
