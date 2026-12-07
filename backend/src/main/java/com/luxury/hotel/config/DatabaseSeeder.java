package com.luxury.hotel.config;

import com.luxury.hotel.entity.*;
import com.luxury.hotel.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Component
@RequiredArgsConstructor
@Slf4j
public class DatabaseSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final HotelRepository hotelRepository;
    private final RoomCategoryRepository roomCategoryRepository;
    private final RoomRepository roomRepository;
    private final AmenityRepository amenityRepository;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final ReviewRepository reviewRepository;
    private final StaffRepository staffRepository;
    private final PromotionRepository promotionRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) throws Exception {
        // If already seeded, check and fix the Nuwara Eliya image URL if it matches the broken one
        if (userRepository.count() > 0) {
            hotelRepository.findByHotelName("Sheyu Shangcheng").ifPresent(hotel -> {
                if (hotel.getImage().contains("photo-1563911302283-d2bc1d982df5")) {
                    hotel.setImage("https://images.unsplash.com/photo-1520250497591-112f2f40a3f4?auto=format&q=80&w=1200&h=600&fit=crop");
                    hotelRepository.save(hotel);
                    log.info("Updated Sheyu Shangcheng broken image link to working URL.");
                }
            });
            // Self-healing staff seed if count is low or staff login accounts are missing
            long staffUserCount = userRepository.findByRole(Role.STAFF).size();
            if (staffRepository.count() < 24 || staffUserCount < 17) {
                staffRepository.findAll().forEach(s -> {
                    userRepository.findByEmail(s.getEmail()).ifPresent(userRepository::delete);
                });
                staffRepository.deleteAll();
                seedStaff();
                log.info("Self-healed: Seeded multi-staff registry and login credentials for all 8 hotels.");
            }
            backfillChineseHotelFields();
            log.info("Database already seeded. Skipping seeder.");
            return;
        }

        log.info("Starting database seeding for Sri Lankan Hotels (No Spas)...");

        // 1. Seed Users
        User admin = User.builder()
                .firstName("Akshaya")
                .lastName("Sanchith")
                .email("admin@luxury.com")
                .password(passwordEncoder.encode("admin123"))
                .phone("+86 138 0013 8000")
                .role(Role.ADMIN)
                .status(UserStatus.ACTIVE)
                .profileImage("https://images.unsplash.com/photo-1573496359142-b8d87734a5a2?auto=format&q=80&w=150&h=150&fit=crop")
                .build();
        userRepository.save(admin);

        User staff = User.builder()
                .firstName("Vimalarajan")
                .lastName("Rajini")
                .email("staff@luxury.com")
                .password(passwordEncoder.encode("staff123"))
                .phone("+86 139 1234 5678")
                .role(Role.STAFF)
                .status(UserStatus.ACTIVE)
                .profileImage("https://images.unsplash.com/photo-1560250097-0b93528c311a?auto=format&q=80&w=150&h=150&fit=crop")
                .build();
        userRepository.save(staff);

        User customer1 = User.builder()
                .firstName("Khaviya")
                .lastName("Harislan")
                .email("customer@luxury.com")
                .password(passwordEncoder.encode("customer123"))
                .phone("+86 136 5555 0122")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .profileImage("https://images.unsplash.com/photo-1494790108377-be9c29b29330?auto=format&q=80&w=150&h=150&fit=crop")
                .build();
        userRepository.save(customer1);

        User customer2 = User.builder()
                .firstName("Jasmitha")
                .lastName("Harislan")
                .email("jasmitha@example.com")
                .password(passwordEncoder.encode("customer123"))
                .phone("+86 137 5555 0133")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .profileImage("https://images.unsplash.com/photo-1500648767791-00dcc994a43e?auto=format&q=80&w=150&h=150&fit=crop")
                .build();
        userRepository.save(customer2);

        // 2. Seed Room Categories
        RoomCategory standard = roomCategoryRepository.save(RoomCategory.builder().categoryName("Standard Room").description("Classic comfort with modern touches, suitable for couples.").build());
        RoomCategory deluxe = roomCategoryRepository.save(RoomCategory.builder().categoryName("Deluxe Room").description("Spacious layouts, garden or mountain views, premium linens.").build());
        RoomCategory family = roomCategoryRepository.save(RoomCategory.builder().categoryName("Family Suite").description("Separate living spaces and multiple beds, built for families.").build());
        RoomCategory suite = roomCategoryRepository.save(RoomCategory.builder().categoryName("Executive Suite").description("Luxury living areas, workspace, panoramic views, marble bathrooms.").build());
        RoomCategory luxurySuite = roomCategoryRepository.save(RoomCategory.builder().categoryName("Presidential Penthouse").description("The pinnacle of luxury. Private plunge pool, 24/7 butler service, private dining room.").build());
        RoomCategory presidentialSuite = roomCategoryRepository.save(RoomCategory.builder().categoryName("Presidential Suite").description("Panoramic views, a private lounge, marble bathrooms, and 24/7 butler service.").build());
        RoomCategory superiorSuite = roomCategoryRepository.save(RoomCategory.builder().categoryName("Superior Suite").description("A spacious suite with a separate living area, garden views, and premium amenities.").build());

        // 3. Seed Amenities (Replacing Spa with Private Garden Access)
        Amenity wifi = amenityRepository.save(Amenity.builder().amenityName("High-Speed WiFi").build());
        Amenity pool = amenityRepository.save(Amenity.builder().amenityName("Infinity Pool Access").build());
        Amenity ac = amenityRepository.save(Amenity.builder().amenityName("Climate Control A/C").build());
        Amenity tv = amenityRepository.save(Amenity.builder().amenityName("Smart LED TV").build());
        Amenity minibar = amenityRepository.save(Amenity.builder().amenityName("Gourmet Mini Bar").build());
        Amenity parking = amenityRepository.save(Amenity.builder().amenityName("Valet Parking").build());
        Amenity garden = amenityRepository.save(Amenity.builder().amenityName("Private Garden Access").build());
        Amenity gym = amenityRepository.save(Amenity.builder().amenityName("24/7 Fitness Center").build());

        Set<Amenity> premiumAmenities = new HashSet<>(Arrays.asList(wifi, pool, ac, tv, minibar, parking, garden, gym));
        Set<Amenity> standardAmenities = new HashSet<>(Arrays.asList(wifi, ac, tv, gym));

        // 4. Seed Sri Lankan Hotels (5 Hotels, NO Spas, High-Quality Images)
        Hotel GalleFortResort = Hotel.builder()
                .hotelName("Weimingsong Pudong")
                .description("Combining the ease of home with the professionalism of a hotel, we create immersive living scenes through heartfelt expression, thoughtful design, unconventional details, and diverse mixed-use offerings, providing aspiring explorers with constant inspiration and richer possibilities.")
                .address("No. 1 Century Avenue, Pudong New Area, Shanghai")
                .city("Shanghai")
                .country("Pudong New Area")
                .starRating(4.9)
                .contactNumber("+86 138 1688 3721")
                .email("dambulla@lantinghotel.com")
                .image("/hotels/weimingsong.jpg")
                .build();
        hotelRepository.save(GalleFortResort);

        Hotel EllaLodge = Hotel.builder()
                .hotelName("Xuguang Nanshan")
                .description("Perfectly positioned with a distinctive artistic sensibility, we serve those who pursue a refined quality of life, gathering the quiet strength of inner calm.")
                .address("No. 9037 Shennan Avenue, Nanshan District, Shenzhen")
                .city("Shenzhen")
                .country("Nanshan District")
                .starRating(4.8)
                .contactNumber("+86 139 2688 5390")
                .email("ella@lantinghotel.com")
                .image("/hotels/xuguang.jpg")
                .build();
        hotelRepository.save(EllaLodge);

        Hotel NegomboHotel = Hotel.builder()
                .hotelName("Yujian Wuchang")
                .description("Departing from the water imagery of lan, Yu builds a more universal sense of separation and exclusivity; Jian replaces the subtlety of hidden with a direct statement of both physical and psychological distance. The name carries an innate sense of spatial coordinates, evoking a spiritual island away from daily life without further explanation, and meeting contemporary desires for micro-retreats and light escapes.")
                .address("No. 1 Sheshan Xishanpo, Wuchang District, Wuhan")
                .city("Wuhan")
                .country("Wuchang District")
                .starRating(4.7)
                .contactNumber("+86 137 8755 6412")
                .email("haputale@lantinghotel.com")
                .image("/hotels/yujian.jpg")
                .build();
        hotelRepository.save(NegomboHotel);

        Hotel KandyHotel = Hotel.builder()
                .hotelName("Lixiangzhi Lixia")
                .description("Pop-up shops by local curators, open-air rooftop cinema, and city walking maps co-created by guests make this a living archive of youth culture.")
                .address("No. 1 Baotuquan South Road, Lixia District, Jinan")
                .city("Jinan")
                .country("Lixia District")
                .starRating(4.8)
                .contactNumber("+86 136 8166 2048")
                .email("kandy@lantinghotel.com")
                .image("/hotels/lixiangzhi.jpg")
                .build();
        hotelRepository.save(KandyHotel);

        Hotel WeligamaHotel = Hotel.builder()
                .hotelName("Jiwusuo Shinan")
                .description("Test-sleep-ready emerging designer furniture, rotating monthly themed exhibitions, and a permanent wall displaying guest works create an ever-running showcase of life aesthetics.")
                .address("No. 8 Laiyang Road, Shinan District, Qingdao")
                .city("Qingdao")
                .country("Shinan District")
                .starRating(4.7)
                .contactNumber("+86 135 8577 3196")
                .email("anuradhapura@lantinghotel.com")
                .image("/hotels/jiwusuo.png")
                .build();
        hotelRepository.save(WeligamaHotel);

        Hotel SigiriyaHeritageResort = Hotel.builder()
                .hotelName("Heguangli Dongcheng")
                .description("A pick-your-own organic garden, parent-child craft workshops, and age-tiered nature exploration trails make this a growth community that nourishes family bonds.")
                .address("East Chang'an Avenue, Dongcheng District, Beijing")
                .city("Beijing")
                .country("Dongcheng District")
                .starRating(4.9)
                .contactNumber("+86 138 6522 8847")
                .email("sigiriya@lantinghotel.com")
                .image("/hotels/heguangli.jpg")
                .build();
        hotelRepository.save(SigiriyaHeritageResort);

        Hotel BentotaBeachfrontVilla = Hotel.builder()
                .hotelName("Qike Haizhu")
                .description("Modular spaces that adapt on demand, a community late-night canteen, and flexible leases with worry-free changes make this an instant anchor of belonging for urban nomads.")
                .address("No. 222 Yuejiang West Road, Haizhu District, Guangzhou")
                .city("Guangzhou")
                .country("Haizhu District")
                .starRating(4.8)
                .contactNumber("+86 139 3866 7521")
                .email("matale@lantinghotel.com")
                .image("/hotels/qike.jpg")
                .build();
        hotelRepository.save(BentotaBeachfrontVilla);

        Hotel NuwaraEliyaTeaBungalow = Hotel.builder()
                .hotelName("Sheyu Shangcheng")
                .description("Handwritten local living guides from the host, a no-menu home-style table, and take-home local souvenirs make this a spiritual haven against standardization.")
                .address("Block A, Civic Center, No. 18 Jiefang East Road, Shangcheng District, Hangzhou")
                .city("Hangzhou")
                .country("Shangcheng District")
                .starRating(4.9)
                .contactNumber("+86 137 8699 4230")
                .email("nuwaraeliya@lantinghotel.com")
                .image("/hotels/sheyu.jpg")
                .build();
        hotelRepository.save(NuwaraEliyaTeaBungalow);

        // Populate Chinese counterparts for the seeded hotels
        backfillChineseHotelFields();

        // 5. Seed Rooms
        // Galle Rooms
        Room galle1 = Room.builder()
                .hotel(GalleFortResort)
                .category(standard)
                .roomNumber("101")
                .floorNumber(1)
                .capacity(2)
                .pricePerNight(cny(12000.00)) // 按 40 LKR = 1 CNY 折算为人民币
                .roomSize(400)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("https://images.unsplash.com/photo-1590490360182-c33d57733427?auto=format&q=80&w=600&h=400&fit=crop")
                .amenities(standardAmenities)
                .build();
        roomRepository.save(galle1);

        Room galle2 = Room.builder()
                .hotel(GalleFortResort)
                .category(deluxe)
                .roomNumber("201")
                .floorNumber(2)
                .capacity(2)
                .pricePerNight(cny(13500.00))
                .roomSize(550)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("/rooms/room-201.jpg")
                .amenities(premiumAmenities)
                .build();
        roomRepository.save(galle2);

        Room galle3 = Room.builder()
                .hotel(GalleFortResort)
                .category(suite)
                .roomNumber("301")
                .floorNumber(3)
                .capacity(4)
                .pricePerNight(cny(14500.00))
                .roomSize(850)
                .roomStatus(RoomStatus.BOOKED)
                .image("https://images.unsplash.com/photo-1582719478250-c89cae4dc85b?auto=format&q=80&w=600&h=400&fit=crop")
                .amenities(premiumAmenities)
                .build();
        roomRepository.save(galle3);

        Room galle4 = Room.builder()
                .hotel(GalleFortResort)
                .category(luxurySuite)
                .roomNumber("PH-1")
                .floorNumber(5)
                .capacity(4)
                .pricePerNight(cny(14900.00))
                .roomSize(1500)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("https://images.unsplash.com/photo-1502672260266-1c1ef2d93688?auto=format&q=80&w=600&h=400&fit=crop")
                .amenities(premiumAmenities)
                .build();
        roomRepository.save(galle4);

        // Ella Rooms
        Room ella1 = Room.builder()
                .hotel(EllaLodge)
                .category(standard)
                .roomNumber("101")
                .floorNumber(1)
                .capacity(2)
                .pricePerNight(cny(14000.00))
                .roomSize(380)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("https://images.unsplash.com/photo-1618773928121-c32242e63f39?auto=format&q=80&w=600&h=400&fit=crop")
                .amenities(standardAmenities)
                .build();
        roomRepository.save(ella1);

        Room ella2 = Room.builder()
                .hotel(EllaLodge)
                .category(deluxe)
                .roomNumber("205")
                .floorNumber(2)
                .capacity(2)
                .pricePerNight(cny(13800.00))
                .roomSize(520)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("https://images.unsplash.com/photo-1566665797739-1674de7a421a?auto=format&q=80&w=600&h=400&fit=crop")
                .amenities(premiumAmenities)
                .build();
        roomRepository.save(ella2);

        Room ella3 = Room.builder()
                .hotel(EllaLodge)
                .category(presidentialSuite)
                .roomNumber("303")
                .floorNumber(3)
                .capacity(4)
                .pricePerNight(cny(52000.00))
                .roomSize(1200)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("/hotels/xuguang-303.jpg")
                .amenities(premiumAmenities)
                .build();
        roomRepository.save(ella3);

        // Negombo Rooms
        Room negombo1 = Room.builder()
                .hotel(NegomboHotel)
                .category(deluxe)
                .roomNumber("305")
                .floorNumber(3)
                .capacity(2)
                .pricePerNight(cny(13200.00))
                .roomSize(500)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("https://images.unsplash.com/photo-1591088398332-8a7791972843?auto=format&q=80&w=600&h=400&fit=crop")
                .amenities(premiumAmenities)
                .build();
        roomRepository.save(negombo1);

        Room negombo2 = Room.builder()
                .hotel(NegomboHotel)
                .category(standard)
                .roomNumber("303")
                .floorNumber(3)
                .capacity(2)
                .pricePerNight(cny(12800.00))
                .roomSize(380)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("/hotels/yujian-303.jpg")
                .amenities(standardAmenities)
                .build();
        roomRepository.save(negombo2);

        // Kandy Rooms
        Room kandy1 = Room.builder()
                .hotel(KandyHotel)
                .category(suite)
                .roomNumber("K-201")
                .floorNumber(2)
                .capacity(2)
                .pricePerNight(cny(14200.00))
                .roomSize(700)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("https://images.unsplash.com/photo-1582719478250-c89cae4dc85b?auto=format&q=80&w=600&h=400&fit=crop")
                .amenities(premiumAmenities)
                .build();
        roomRepository.save(kandy1);

        Room kandy2 = Room.builder()
                .hotel(KandyHotel)
                .category(superiorSuite)
                .roomNumber("303")
                .floorNumber(3)
                .capacity(3)
                .pricePerNight(cny(39200.00))
                .roomSize(650)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("/hotels/lixiangzhi-303.jpg")
                .amenities(premiumAmenities)
                .build();
        roomRepository.save(kandy2);

        // Weligama Rooms
        Room weligama1 = Room.builder()
                .hotel(WeligamaHotel)
                .category(deluxe)
                .roomNumber("W-102")
                .floorNumber(1)
                .capacity(2)
                .pricePerNight(cny(13900.00))
                .roomSize(600)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("/hotels/jiwusuo-w102.jpg")
                .amenities(premiumAmenities)
                .build();
        roomRepository.save(weligama1);

        Room weligama2 = Room.builder()
                .hotel(WeligamaHotel)
                .category(standard)
                .roomNumber("W-202")
                .floorNumber(2)
                .capacity(2)
                .pricePerNight(cny(12000.00))
                .roomSize(360)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("/hotels/jiwusuo-w202.jpg")
                .amenities(standardAmenities)
                .build();
        roomRepository.save(weligama2);

        // Sigiriya Rooms
        Room sigiriya1 = Room.builder()
                .hotel(SigiriyaHeritageResort)
                .category(standard)
                .roomNumber("SIG-101")
                .floorNumber(1)
                .capacity(2)
                .pricePerNight(cny(11000.00))
                .roomSize(420)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("https://images.unsplash.com/photo-1618773928121-c32242e63f39?auto=format&q=80&w=600&h=400&fit=crop")
                .amenities(standardAmenities)
                .build();
        roomRepository.save(sigiriya1);

        Room sigiriya2 = Room.builder()
                .hotel(SigiriyaHeritageResort)
                .category(deluxe)
                .roomNumber("SIG-201")
                .floorNumber(2)
                .capacity(2)
                .pricePerNight(cny(13000.00))
                .roomSize(580)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("https://images.unsplash.com/photo-1590490360182-c33d57733427?auto=format&q=80&w=600&h=400&fit=crop")
                .amenities(premiumAmenities)
                .build();
        roomRepository.save(sigiriya2);

        Room sigiriya3 = Room.builder()
                .hotel(SigiriyaHeritageResort)
                .category(suite)
                .roomNumber("SIG-301")
                .floorNumber(3)
                .capacity(4)
                .pricePerNight(cny(14800.00))
                .roomSize(900)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("https://images.unsplash.com/photo-1582719478250-c89cae4dc85b?auto=format&q=80&w=600&h=400&fit=crop")
                .amenities(premiumAmenities)
                .build();
        roomRepository.save(sigiriya3);

        // Bentota Rooms
        Room bentota1 = Room.builder()
                .hotel(BentotaBeachfrontVilla)
                .category(deluxe)
                .roomNumber("BEN-101")
                .floorNumber(1)
                .capacity(2)
                .pricePerNight(cny(12800.00))
                .roomSize(520)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("/hotels/qike-deluxe.jpg")
                .amenities(premiumAmenities)
                .build();
        roomRepository.save(bentota1);

        Room bentota2 = Room.builder()
                .hotel(BentotaBeachfrontVilla)
                .category(suite)
                .roomNumber("BEN-201")
                .floorNumber(2)
                .capacity(4)
                .pricePerNight(cny(14600.00))
                .roomSize(880)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("https://images.unsplash.com/photo-1502672260266-1c1ef2d93688?auto=format&q=80&w=600&h=400&fit=crop")
                .amenities(premiumAmenities)
                .build();
        roomRepository.save(bentota2);

        // Nuwara Eliya Rooms
        Room nuwaraEliya1 = Room.builder()
                .hotel(NuwaraEliyaTeaBungalow)
                .category(deluxe)
                .roomNumber("NE-101")
                .floorNumber(1)
                .capacity(2)
                .pricePerNight(cny(12400.00))
                .roomSize(490)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("https://images.unsplash.com/photo-1618773928121-c32242e63f39?auto=format&q=80&w=600&h=400&fit=crop")
                .amenities(standardAmenities)
                .build();
        roomRepository.save(nuwaraEliya1);

        Room nuwaraEliya2 = Room.builder()
                .hotel(NuwaraEliyaTeaBungalow)
                .category(suite)
                .roomNumber("NE-201")
                .floorNumber(2)
                .capacity(2)
                .pricePerNight(cny(14400.00))
                .roomSize(750)
                .roomStatus(RoomStatus.AVAILABLE)
                .image("https://images.unsplash.com/photo-1566665797739-1674de7a421a?auto=format&q=80&w=600&h=400&fit=crop")
                .amenities(premiumAmenities)
                .build();
        roomRepository.save(nuwaraEliya2);

        // 6. Seed Promotions
        Promotion promo1 = Promotion.builder()
                .title("WELCOME10")
                .discountPercentage(BigDecimal.valueOf(10.00))
                .startDate(LocalDate.now().minusDays(30))
                .endDate(LocalDate.now().plusMonths(6))
                .status("ACTIVE")
                .build();
        promotionRepository.save(promo1);

        Promotion promo2 = Promotion.builder()
                .title("LUXURY25")
                .discountPercentage(BigDecimal.valueOf(25.00))
                .startDate(LocalDate.now().minusDays(5))
                .endDate(LocalDate.now().plusDays(30))
                .status("ACTIVE")
                .build();
        promotionRepository.save(promo2);

        // 7. Seed Staff
        seedStaff();

        // 8. Seed Historical Bookings (To populate charts) with Sri Lankan Payment Channels
        LocalDate today = LocalDate.now();
        // Month - 2 Completed Booking
        Booking pastBooking1 = Booking.builder()
                .user(customer1)
                .room(galle2) // Galle Deluxe
                .checkInDate(today.minusMonths(2))
                .checkOutDate(today.minusMonths(2).plusDays(3))
                .guestCount(2)
                .totalAmount(cny(13500.00).multiply(BigDecimal.valueOf(3)))
                .bookingStatus(BookingStatus.COMPLETED)
                .build();
        bookingRepository.save(pastBooking1);

        Payment payment1 = Payment.builder()
                .booking(pastBooking1)
                .amount(pastBooking1.getTotalAmount())
                .paymentMethod("FriMi")
                .transactionId("TXN-SEED-SL-01")
                .paymentStatus(PaymentStatus.COMPLETED)
                .build();
        paymentRepository.save(payment1);

        // Month - 1 Completed Booking
        Booking pastBooking2 = Booking.builder()
                .user(customer2)
                .room(negombo1) // Negombo Deluxe
                .checkInDate(today.minusMonths(1))
                .checkOutDate(today.minusMonths(1).plusDays(4))
                .guestCount(2)
                .totalAmount(cny(13200.00).multiply(BigDecimal.valueOf(4)))
                .bookingStatus(BookingStatus.COMPLETED)
                .build();
        bookingRepository.save(pastBooking2);

        Payment payment2 = Payment.builder()
                .booking(pastBooking2)
                .amount(pastBooking2.getTotalAmount())
                .paymentMethod("Dialog ezCash")
                .transactionId("TXN-SEED-SL-02")
                .paymentStatus(PaymentStatus.COMPLETED)
                .build();
        paymentRepository.save(payment2);

        // Active Booking (Booked Room status, Confirmed Booking status)
        Booking activeBooking = Booking.builder()
                .user(customer1)
                .room(galle3) // Galle Suite - Booked
                .checkInDate(today.plusDays(5))
                .checkOutDate(today.plusDays(10))
                .guestCount(2)
                .totalAmount(cny(14500.00).multiply(BigDecimal.valueOf(5)))
                .bookingStatus(BookingStatus.CONFIRMED)
                .build();
        bookingRepository.save(activeBooking);

        Payment payment3 = Payment.builder()
                .booking(activeBooking)
                .amount(activeBooking.getTotalAmount())
                .paymentMethod("mCash")
                .transactionId("TXN-SEED-SL-03")
                .paymentStatus(PaymentStatus.COMPLETED)
                .build();
        paymentRepository.save(payment3);

        // 9. Seed Reviews
        Review rev1 = Review.builder()
                .user(customer1)
                .hotel(GalleFortResort)
                .rating(5)
                .comment("Absolute paradise! The colonial architecture of Dambulla and the misty hills are out of this world. Highly recommend the Deluxe Room!")
                .build();
        reviewRepository.save(rev1);

        Review rev2 = Review.builder()
                .user(customer2)
                .hotel(NegomboHotel)
                .rating(4)
                .comment("Excellent dining services and gorgeous garden views. Room service was slightly slow on Friday night, but overall a premium stay.")
                .build();
        reviewRepository.save(rev2);

        log.info("Database seeded successfully with {} users, {} hotels, and {} rooms.",
                userRepository.count(), hotelRepository.count(), roomRepository.count());
    }

    // 原始种子数据以斯里兰卡卢比（LKR）计价，按 40 LKR = 1 CNY 折算为人民币，并取整到 10 元
    private static BigDecimal cny(double lkrAmount) {
        return BigDecimal.valueOf(Math.round(lkrAmount / 40.0 / 10.0) * 10.0).setScale(2, RoundingMode.HALF_UP);
    }

    private void seedStaff() {
        Hotel galle = hotelRepository.findByHotelName("Weimingsong Pudong").orElse(null);
        Hotel ella = hotelRepository.findByHotelName("Xuguang Nanshan").orElse(null);
        Hotel negombo = hotelRepository.findByHotelName("Yujian Wuchang").orElse(null);
        Hotel kandy = hotelRepository.findByHotelName("Lixiangzhi Lixia").orElse(null);
        Hotel weligama = hotelRepository.findByHotelName("Jiwusuo Shinan").orElse(null);
        Hotel sigiriya = hotelRepository.findByHotelName("Heguangli Dongcheng").orElse(null);
        Hotel bentota = hotelRepository.findByHotelName("Qike Haizhu").orElse(null);
        Hotel nuwara = hotelRepository.findByHotelName("Sheyu Shangcheng").orElse(null);

        // galle staff
        if (galle != null) {
            saveStaffAndUser(Staff.builder().firstName("Vimalarajan").lastName("Rajini").email("staff@luxury.com").role("Receptionist").salary(cny(90000.00)).assignedHotel(galle).build());
            saveStaffAndUser(Staff.builder().firstName("Lydia").lastName("Sterling").email("lydia@resorts.com").role("Receptionist").salary(cny(85000.00)).assignedHotel(galle).build());
            saveStaffAndUser(Staff.builder().firstName("James").lastName("Alwis").email("james@resorts.com").role("Receptionist").salary(cny(130000.00)).assignedHotel(galle).build());
            saveStaffAndUser(Staff.builder().firstName("Kamal").lastName("Perera").email("kamal@resorts.com").role("Housekeeper").salary(cny(45000.00)).assignedHotel(galle).build());
        }
        // ella staff
        if (ella != null) {
            saveStaffAndUser(Staff.builder().firstName("Markus").lastName("Vance").email("markus@resorts.com").role("Receptionist").salary(cny(125000.00)).assignedHotel(ella).build());
            saveStaffAndUser(Staff.builder().firstName("Priyantha").lastName("Bandara").email("priyantha@resorts.com").role("Receptionist").salary(cny(80000.00)).assignedHotel(ella).build());
            saveStaffAndUser(Staff.builder().firstName("Suresh").lastName("Kumara").email("suresh@resorts.com").role("Housekeeper").salary(cny(43000.00)).assignedHotel(ella).build());
        }
        // negombo staff
        if (negombo != null) {
            saveStaffAndUser(Staff.builder().firstName("Anura").lastName("Fernando").email("anura@resorts.com").role("Receptionist").salary(cny(82000.00)).assignedHotel(negombo).build());
            saveStaffAndUser(Staff.builder().firstName("Sajith").lastName("Silva").email("sajith@resorts.com").role("Receptionist").salary(cny(120000.00)).assignedHotel(negombo).build());
            saveStaffAndUser(Staff.builder().firstName("Sunil").lastName("Shantha").email("sunil@resorts.com").role("Housekeeper").salary(cny(44000.00)).assignedHotel(negombo).build());
        }
        // kandy staff
        if (kandy != null) {
            saveStaffAndUser(Staff.builder().firstName("Kusal").lastName("Mendis").email("kusal@resorts.com").role("Receptionist").salary(cny(84000.00)).assignedHotel(kandy).build());
            saveStaffAndUser(Staff.builder().firstName("Ranil").lastName("Jayawardene").email("ranil@resorts.com").role("Receptionist").salary(cny(135000.00)).assignedHotel(kandy).build());
            saveStaffAndUser(Staff.builder().firstName("Mahela").lastName("Silva").email("mahela@resorts.com").role("Housekeeper").salary(cny(46000.00)).assignedHotel(kandy).build());
        }
        // weligama staff
        if (weligama != null) {
            saveStaffAndUser(Staff.builder().firstName("Suranga").lastName("Lakmal").email("suranga@resorts.com").role("Receptionist").salary(cny(81000.00)).assignedHotel(weligama).build());
            saveStaffAndUser(Staff.builder().firstName("Dinesh").lastName("Chandimal").email("dinesh@resorts.com").role("Receptionist").salary(cny(128000.00)).assignedHotel(weligama).build());
            saveStaffAndUser(Staff.builder().firstName("Roshan").lastName("Perera").email("roshan_h@resorts.com").role("Housekeeper").salary(cny(42000.00)).assignedHotel(weligama).build());
        }
        // sigiriya staff
        if (sigiriya != null) {
            saveStaffAndUser(Staff.builder().firstName("Ruwan").lastName("Silva").email("ruwan@resorts.com").role("Receptionist").salary(cny(95000.00)).assignedHotel(sigiriya).build());
            saveStaffAndUser(Staff.builder().firstName("Roshan").lastName("Siriwardena").email("roshan_s@resorts.com").role("Receptionist").salary(cny(83000.00)).assignedHotel(sigiriya).build());
            saveStaffAndUser(Staff.builder().firstName("Asanka").lastName("Gunawardene").email("asanka@resorts.com").role("Housekeeper").salary(cny(45000.00)).assignedHotel(sigiriya).build());
        }
        // bentota staff
        if (bentota != null) {
            saveStaffAndUser(Staff.builder().firstName("Nishantha").lastName("Perera").email("nishantha@resorts.com").role("Receptionist").salary(cny(135000.00)).assignedHotel(bentota).build());
            saveStaffAndUser(Staff.builder().firstName("Udaya").lastName("Kumara").email("udaya@resorts.com").role("Receptionist").salary(cny(85000.00)).assignedHotel(bentota).build());
            saveStaffAndUser(Staff.builder().firstName("Nuwan").lastName("Pradeep").email("nuwan@resorts.com").role("Housekeeper").salary(cny(47000.00)).assignedHotel(bentota).build());
        }
        // nuwara staff
        if (nuwara != null) {
            saveStaffAndUser(Staff.builder().firstName("Dilini").lastName("Jayasekara").email("dilini@resorts.com").role("Receptionist").salary(cny(90000.00)).assignedHotel(nuwara).build());
            saveStaffAndUser(Staff.builder().firstName("Thilan").lastName("Samarasinghe").email("thilan@resorts.com").role("Receptionist").salary(cny(140000.00)).assignedHotel(nuwara).build());
            saveStaffAndUser(Staff.builder().firstName("Chatura").lastName("de Silva").email("chatura@resorts.com").role("Housekeeper").salary(cny(48000.00)).assignedHotel(nuwara).build());
        }
    }

    /**
     * Fill the *_zh columns for seeded hotels when they are still empty.
     * Never overwrites values that an administrator has already edited.
     */
    private void backfillChineseHotelFields() {
        for (Hotel hotel : hotelRepository.findAll()) {
            if (hotel.getHotelNameZh() != null && !hotel.getHotelNameZh().isBlank()) {
                continue;
            }
            String[] zh = chineseHotelContent(hotel.getHotelName());
            if (zh == null) {
                continue;
            }
            hotel.setHotelNameZh(zh[0]);
            hotel.setDescriptionZh(zh[1]);
            hotel.setAddressZh(zh[2]);
            hotel.setCityZh(zh[3]);
            hotel.setCountryZh(zh[4]);
            hotelRepository.save(hotel);
        }
        log.info("Ensured Chinese hotel fields are populated.");
    }

    private String[] chineseHotelContent(String hotelName) {
        return switch (hotelName) {
            case "Weimingsong Pudong" -> new String[]{
                    "浦东新区未名颂",
                    "融合了Home的轻松自在和Hotel的专业品质，通过忠于内心的表达、别有巧思的设计、打破常规的细节和多元复合的业态，打造浸润式的生活场景。为有志阶层探索精彩世界提供源源不断的灵感和更多丰富的可能性。",
                    "上海市浦东新区世纪大道1号", "上海", "浦东新区"};
            case "Xuguang Nanshan" -> new String[]{
                    "南山区序光",
                    "坐拥完美的地理优势，具有独特的艺术品位，专注服务于对生活品质有追求的人群，凝聚内心宁静的力量",
                    "深圳市南山区深南大道9037号", "深圳", "南山区"};
            case "Yujian Wuchang" -> new String[]{
                    "武昌区屿间",
                    "脱离“澜”的水意象，用“屿”构建更普世的隔离感与专属感；“间”替代“隐”的含蓄，直接点明“物理与心理的双重距离”。名字自带空间坐标感，无需额外解释即可让人联想到“远离日常的精神岛屿”，契合当代人对“微度假”“轻避世”的需求。",
                    "武汉市武昌区蛇山西山坡特1号", "武汉", "武昌区"};
            case "Lixiangzhi Lixia" -> new String[]{
                    "历下区里巷志",
                    "本地主理人快闪店、屋顶露天电影、住客共创的城市漫游地图，是青年文化的活态档案馆",
                    "济南市历下区趵突泉南路1号", "济南", "历下区"};
            case "Jiwusuo Shinan" -> new String[]{
                    "市南区集物所",
                    "可试睡的新锐设计师家具、每月更换的主题展览、住客作品永久陈列墙，是永不落幕的生活美学提案现场。",
                    "青岛市市南区莱阳路8号", "青岛", "市南区"};
            case "Heguangli Dongcheng" -> new String[]{
                    "东城区禾光里",
                    "可采摘的有机菜园、父母与孩子共创的手作工坊、按年龄分层的自然探索路线，是滋养亲子关系的成长社区。",
                    "北京市东城区东长安街", "北京", "东城区"};
            case "Qike Haizhu" -> new String[]{
                    "海珠区栖刻",
                    "可按需切换的模块化空间、社区共享的深夜食堂、灵活租期的无忧退改服务，是城市游牧者的“即时归属支点”",
                    "广州市海珠区阅江西路222号", "广州", "海珠区"};
            case "Sheyu Shangcheng" -> new String[]{
                    "上城区舍予",
                    "主理人手写的在地生活指南、无菜单的家常餐桌、可带走的在地风物伴手礼，是反标准化的精神栖息地。",
                    "杭州市上城区解放东路18号市民中心A座", "杭州", "上城区"};
            default -> null;
        };
    }

    private void saveStaffAndUser(Staff staff) {
        staffRepository.save(staff);
        if (!userRepository.existsByEmail(staff.getEmail())) {
            User user = User.builder()
                    .firstName(staff.getFirstName())
                    .lastName(staff.getLastName())
                    .email(staff.getEmail())
                    .password(passwordEncoder.encode("staff123"))
                    .role(Role.STAFF)
                    .status(UserStatus.ACTIVE)
                    .build();
            userRepository.save(user);
        }
    }
}
