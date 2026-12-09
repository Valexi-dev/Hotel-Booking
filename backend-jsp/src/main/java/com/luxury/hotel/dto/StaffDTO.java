package com.luxury.hotel.dto;

import java.math.BigDecimal;

/**
 * JavaBean matching the staff payload returned by the former Spring Boot API.
 */
public class StaffDTO {

    private Long staffId;
    private String firstName;
    private String lastName;
    private String email;
    private String role;
    private BigDecimal salary;
    private Long assignedHotelId;
    private String assignedHotelName;

    public Long getStaffId() {
        return staffId;
    }

    public void setStaffId(Long staffId) {
        this.staffId = staffId;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public BigDecimal getSalary() {
        return salary;
    }

    public void setSalary(BigDecimal salary) {
        this.salary = salary;
    }

    public Long getAssignedHotelId() {
        return assignedHotelId;
    }

    public void setAssignedHotelId(Long assignedHotelId) {
        this.assignedHotelId = assignedHotelId;
    }

    public String getAssignedHotelName() {
        return assignedHotelName;
    }

    public void setAssignedHotelName(String assignedHotelName) {
        this.assignedHotelName = assignedHotelName;
    }
}
