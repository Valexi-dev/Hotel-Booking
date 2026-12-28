package com.luxury.hotel.service;

import com.luxury.hotel.config.SchemaInitializer;
import com.luxury.hotel.dao.RoomDao;
import com.luxury.hotel.dto.BookingRequest;
import com.luxury.hotel.dto.RoomDTO;
import com.luxury.hotel.dto.PaymentRequest;
import com.luxury.hotel.exception.ApiException;
import com.luxury.hotel.security.AuthUser;
import com.mysql.cj.jdbc.MysqlDataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 只在显式指定的本地临时库执行。使用项目样例中的酒店 1、房型 1 和客户 3。 */
@EnabledIfEnvironmentVariable(named = "ROOM_TEST_URL", matches = "jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/room_test[?].*")
class RoomStatusMySqlTest {
    private static final AuthUser ADMIN = new AuthUser(1L, "admin@example.test", "ADMIN", "", "", "ACTIVE");
    private static final MysqlDataSource db = new MysqlDataSource();
    private final RoomDao rooms = new RoomDao(db);
    private final BookingService bookings = new BookingService(db);
    private final LocalDate today = LocalDate.now();

    @BeforeAll
    static void initialize() {
        db.setURL(System.getenv("ROOM_TEST_URL"));
        db.setUser(System.getenv("ROOM_TEST_USER"));
        db.setPassword(System.getenv("ROOM_TEST_PASSWORD"));
        SchemaInitializer.initialize(db);
    }

    private RoomDTO room(String status) throws Exception {
        RoomDTO r = new RoomDTO();
        r.setHotelId(1L);
        r.setCategoryId(1L);
        r.setRoomNumber("T-" + UUID.randomUUID().toString().substring(0, 10));
        r.setPricePerNight(new BigDecimal("300.00"));
        r.setCapacity(2);
        r.setRoomSize(45);
        r.setFloorNumber(3);
        r.setRoomStatus(status);
        return rooms.insert(r);
    }

    private BookingRequest request(long id) {
        BookingRequest b = new BookingRequest();
        b.setUserId(3L);
        b.setRoomId(id);
        b.setGuestCount(1);
        b.setCheckInDate(today);
        b.setCheckOutDate(today.plusDays(1));
        return b;
    }

    @Test
    void administratorCanMarkEmptyRoomOccupied() throws Exception {
        RoomDTO r = room("AUTO");
        r.setRoomStatus("OCCUPIED");
        assertTrue(rooms.update(r.getRoomId(), r));
        assertEquals("OCCUPIED", rooms.findById(r.getRoomId()).orElseThrow().getRoomStatus());
        assertFalse(bookings.checkAvailability(r.getRoomId(), today, today.plusDays(1), 1));
        assertThrows(ApiException.class, () -> bookings.createBooking(request(r.getRoomId())));
    }

    @Test
    void administratorCanCorrectDisplayWithoutDoubleSellingOrChangingOrders() throws Exception {
        RoomDTO r = room("AUTO");
        long id = bookings.createBooking(request(r.getRoomId())).getBookingId();
        bookings.updateBookingStatus(id, "CONFIRMED", ADMIN);
        bookings.updateBookingStatus(id, "CHECKED_IN", ADMIN);
        r.setRoomStatus("AVAILABLE");
        rooms.update(r.getRoomId(), r);
        assertEquals("AVAILABLE", rooms.findById(r.getRoomId()).orElseThrow().getRoomStatus());
        assertEquals("CHECKED_IN", bookings.getBookingById(id).getBookingStatus());
        assertFalse(bookings.checkAvailability(r.getRoomId(), today, today.plusDays(1), 1));
        rooms.updateStatus(r.getRoomId(), "AUTO", ADMIN);
        assertStatus(r.getRoomId(), "OCCUPIED", "AUTO");
    }

    private AuthUser receptionist(long hotelId) throws Exception {
        try (var connection = db.getConnection();
             var statement = connection.prepareStatement(
                     "SELECT email FROM staff WHERE assigned_hotel=? AND role='Receptionist' LIMIT 1")) {
            statement.setLong(1, hotelId);
            try (var rs = statement.executeQuery()) {
                assertTrue(rs.next());
                return new AuthUser(2L, rs.getString(1), "STAFF", "", "", "ACTIVE");
            }
        }
    }

    private void assertStatus(long id, String status, String source) throws Exception {
        RoomDTO room = rooms.findById(id).orElseThrow();
        assertEquals(status, room.getRoomStatus());
        assertEquals(source, room.getRoomStatusSource());
    }

    @Test
    void receptionistCannotOverrideAdministratorEvenAfterRefresh() throws Exception {
        long id = room("AUTO").getRoomId();
        AuthUser desk = receptionist(1);
        rooms.updateStatus(id, "BOOKED", desk);
        assertStatus(id, "BOOKED", "STAFF");
        rooms.updateStatus(id, "AVAILABLE", ADMIN);
        assertEquals(409, assertThrows(ApiException.class, () -> rooms.updateStatus(id, "BOOKED", desk)).getStatus());
        assertEquals(409, assertThrows(ApiException.class, () -> rooms.updateStatus(id, "AUTO", desk)).getStatus());
        assertStatus(id, "AVAILABLE", "ADMIN");
        rooms.updateStatus(id, "AUTO", ADMIN);
        assertStatus(id, "AVAILABLE", "AUTO");
        rooms.updateStatus(id, "BOOKED", desk);
        rooms.updateStatus(id, "AVAILABLE", desk);
        assertStatus(id, "AVAILABLE", "STAFF");
        assertEquals(403, assertThrows(ApiException.class, () -> rooms.updateStatus(id, "OCCUPIED", desk)).getStatus());
        assertEquals(403, assertThrows(ApiException.class, () -> rooms.updateStatus(id, "BOOKED", receptionist(2))).getStatus());
    }

    @Test
    void preserveLockOnPriceEditAndCheckoutThenRelease() throws Exception {
        RoomDTO r = room("AUTO");
        long id = r.getRoomId();
        long order = bookings.createBooking(request(id)).getBookingId();
        bookings.updateBookingStatus(order, "CONFIRMED", ADMIN);
        assertStatus(id, "BOOKED", "AUTO");
        assertTrue(bookings.checkAvailability(id, today.plusDays(1), today.plusDays(2), 1));
        AuthUser staff = receptionist(1);
        assertEquals(403, assertThrows(ApiException.class,
                () -> bookings.updateBookingStatus(order, "CHECKED_IN", receptionist(2))).getStatus());
        rooms.updateStatus(id, "OCCUPIED", ADMIN);
        assertEquals(409, assertThrows(ApiException.class,
                () -> bookings.updateBookingStatus(order, "CHECKED_IN", staff)).getStatus());
        rooms.updateStatus(id, "AUTO", ADMIN);
        assertStatus(id, "BOOKED", "AUTO");
        bookings.updateBookingStatus(order, "CHECKED_IN", staff);
        assertStatus(id, "OCCUPIED", "AUTO");
        rooms.updateStatus(id, "BOOKED", ADMIN);
        r.setPricePerNight(new BigDecimal("320.00"));
        r.setRoomStatus(null);
        rooms.update(id, r);
        bookings.updateBookingStatus(order, "COMPLETED", staff);
        assertStatus(id, "BOOKED", "ADMIN");
        rooms.updateStatus(id, "AUTO", ADMIN);
        assertStatus(id, "AVAILABLE", "AUTO");
        assertTrue(bookings.checkAvailability(id, today, today.plusDays(1), 1));
    }

    @Test
    void paymentAndRefundCannotDisplaceManualStatus() throws Exception {
        long id = room("AUTO").getRoomId();
        long order = bookings.createBooking(request(id)).getBookingId();
        var payments = new PaymentService(db);
        var req = new PaymentRequest();
        req.setBookingId(order);
        req.setPaymentMethod("Cash");
        req.setAmount(new BigDecimal("300.00"));
        var guest = new AuthUser(3L, "guest@example.test", "CUSTOMER", "", "", "ACTIVE");
        rooms.updateStatus(id, "OCCUPIED", ADMIN);
        assertThrows(ApiException.class, () -> payments.processPayment(req, guest));
        assertEquals("PENDING", bookings.getBookingById(order).getBookingStatus());
        rooms.updateStatus(id, "AVAILABLE", ADMIN);
        var payment = payments.processPayment(req, guest);
        assertStatus(id, "AVAILABLE", "ADMIN");
        rooms.updateStatus(id, "OCCUPIED", ADMIN);
        payments.refundPayment(payment.getPaymentId());
        assertStatus(id, "OCCUPIED", "ADMIN");
        assertEquals("CANCELLED", bookings.getBookingById(order).getBookingStatus());
    }

    @Test
    void manualAvailabilityCannotOverrideCapacity() throws Exception {
        long id = room("AVAILABLE").getRoomId();
        assertFalse(bookings.checkAvailability(id, today, today.plusDays(1), 3));
        var room = bookings.checkHotelAvailability(1, today, today.plusDays(1), 3)
                .getRooms().stream().filter(x -> x.getRoomId() == id).findFirst().orElseThrow();
        assertFalse(room.isAvailable());
        assertEquals("CAPACITY", room.getReason());
        var order = request(id);
        order.setGuestCount(3);
        assertThrows(ApiException.class, () -> bookings.createBooking(order));
    }

    @Test
    void manualStatesAreConsistentAcrossListingsAvailabilityAndAnalytics() throws Exception {
        RoomDTO r = room("MAINTENANCE");
        long id = r.getRoomId();
        for (String status : new String[]{"MAINTENANCE", "OCCUPIED", "BOOKED", "AVAILABLE"}) {
            if (!"MAINTENANCE".equals(status)) rooms.updateStatus(id, status, ADMIN);
            boolean available = "AVAILABLE".equals(status);
            assertStatus(id, status, "ADMIN");
            assertEquals(available, rooms.findAvailableByHotelId(1).stream().anyMatch(x -> x.getRoomId() == id));
            var room = bookings.checkHotelAvailability(1, today, today.plusDays(1), 1)
                    .getRooms().stream().filter(x -> x.getRoomId() == id).findFirst().orElseThrow();
            assertEquals(available, room.isAvailable());
            assertEquals(available ? null : status, room.getReason());
            var stats = new AnalyticsService(db).getDashboardAnalytics().getOccupancyRates();
            assertEquals(rooms.findAll().stream().filter(x -> status.equals(x.getRoomStatus())).count(),
                    stats.get(status).longValue());
        }
    }
}
