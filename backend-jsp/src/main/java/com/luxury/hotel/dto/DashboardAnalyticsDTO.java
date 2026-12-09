package com.luxury.hotel.dto;

import java.math.BigDecimal;
import java.util.Map;

/**
 * JavaBean matching the analytics payload returned by the former Spring Boot API.
 */
public class DashboardAnalyticsDTO {

    private long totalHotels;
    private long totalRooms;
    private long totalCustomers;
    private long totalBookings;
    private BigDecimal totalRevenue;
    private long activePromotions;
    private Map<String, BigDecimal> revenueByMonth;
    private Map<String, Long> occupancyRates;

    public long getTotalHotels() {
        return totalHotels;
    }

    public void setTotalHotels(long totalHotels) {
        this.totalHotels = totalHotels;
    }

    public long getTotalRooms() {
        return totalRooms;
    }

    public void setTotalRooms(long totalRooms) {
        this.totalRooms = totalRooms;
    }

    public long getTotalCustomers() {
        return totalCustomers;
    }

    public void setTotalCustomers(long totalCustomers) {
        this.totalCustomers = totalCustomers;
    }

    public long getTotalBookings() {
        return totalBookings;
    }

    public void setTotalBookings(long totalBookings) {
        this.totalBookings = totalBookings;
    }

    public BigDecimal getTotalRevenue() {
        return totalRevenue;
    }

    public void setTotalRevenue(BigDecimal totalRevenue) {
        this.totalRevenue = totalRevenue;
    }

    public long getActivePromotions() {
        return activePromotions;
    }

    public void setActivePromotions(long activePromotions) {
        this.activePromotions = activePromotions;
    }

    public Map<String, BigDecimal> getRevenueByMonth() {
        return revenueByMonth;
    }

    public void setRevenueByMonth(Map<String, BigDecimal> revenueByMonth) {
        this.revenueByMonth = revenueByMonth;
    }

    public Map<String, Long> getOccupancyRates() {
        return occupancyRates;
    }

    public void setOccupancyRates(Map<String, Long> occupancyRates) {
        this.occupancyRates = occupancyRates;
    }
}
