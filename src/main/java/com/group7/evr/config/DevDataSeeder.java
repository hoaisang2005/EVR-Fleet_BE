package com.group7.evr.config;

import com.group7.evr.entity.*;
import com.group7.evr.enums.*;
import com.group7.evr.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Seeds realistic EVR Fleet data in dev profile (H2 in-memory DB) for live browser testing.
 * Accounts (all password: "password123"):
 *   - Admin:    admin@evr.com
 *   - Staff:    tranhung.staff@evr.com (Chi Nhanh Hai Chau)
 *   - Customer: nguyenthuy@email.com
 */
@Component
@Profile("dev")
@RequiredArgsConstructor
@Slf4j
public class DevDataSeeder implements CommandLineRunner {

    private final StationRepository stationRepository;
    private final ModelRepository modelRepository;
    private final VehicleRepository vehicleRepository;
    private final UserRepository userRepository;
    private final ChargingPortRepository chargingPortRepository;
    private final ContractRepository contractRepository;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final FeedbackRepository feedbackRepository;
    private final MaintenanceRepository maintenanceRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        if (stationRepository.count() > 0) return;

        Station st1 = createStation("Chi Nhánh Hải Châu", "123 Bạch Đằng, Q. Hải Châu, Đà Nẵng", "0236123456", "06:00-23:00", 16.0678, 108.2208);
        Station st2 = createStation("Chi Nhánh Thanh Khê", "456 Điện Biên Phủ, Q. Thanh Khê, Đà Nẵng", "0236765432", "24/7", 16.0719, 108.1965);
        Station st3 = createStation("Chi Nhánh Sơn Trà", "789 Ngô Quyền, Q. Sơn Trà, Đà Nẵng", "0236345678", "24/7", 16.0793, 108.2305);

        Model vf5 = createModel("VinFast", "VF 5 Plus", "Compact SUV", "450000", "Màn hình 10 inch;ADAS;Sạc nhanh", "/images/model/vf5.png");
        Model vf8 = createModel("VinFast", "VF 8 Plus", "SUV", "950000", "Màn hình 15.6 inch;ADAS cấp 2+;Sạc nhanh DC 150kW", "/images/model/vf8.png");
        Model vf9 = createModel("VinFast", "VF 9 Plus", "Full-Size SUV", "1350000", "7 chỗ;Sạc nhanh DC 150kW;Cửa sổ trời Panorama", "/images/model/vf9.png");

        Vehicle v1 = createVehicle(vf8, st1, "43A-888.88", "95", "1200", VehicleStatus.AVAILABLE);
        Vehicle v2 = createVehicle(vf5, st1, "43A-555.12", "88", "2400", VehicleStatus.AVAILABLE);
        Vehicle v3 = createVehicle(vf9, st2, "43A-999.01", "92", "800", VehicleStatus.AVAILABLE);
        Vehicle v4 = createVehicle(vf5, st3, "43A-333.45", "80", "3100", VehicleStatus.AVAILABLE);

        User admin = createUser("admin@evr.com", "Nguyễn Văn An", "0901234567", UserRole.ADMIN, null);
        User staff1 = createUser("tranhung.staff@evr.com", "Trần Văn Hùng", "0912345678", UserRole.STAFF, st1);
        User staff2 = createUser("phamhoang.staff@evr.com", "Phạm Văn Hoàng", "0934567890", UserRole.STAFF, st2);
        User customer = createUser("nguyenthuy@email.com", "Nguyễn Thị Thùy", "0978901234", UserRole.CUSTOMER, null);

        ChargingPort p1 = createPort(st1, "HC-AC01", ChargerType.AC_STANDARD, ConnectorType.TYPE_2, "11", "15000", "3858", "1500");
        ChargingPort p2 = createPort(st1, "HC-DC01", ChargerType.DC_FAST, ConnectorType.CCS2, "60", "30000", "3858", "2000");
        ChargingPort p3 = createPort(st1, "HC-UF01", ChargerType.DC_ULTRA_FAST, ConnectorType.CCS2, "150", "50000", "4200", "3000");
        ChargingPort p4 = createPort(st2, "TK-DC01", ChargerType.DC_FAST, ConnectorType.CCS2, "60", "30000", "3858", "2000");
        ChargingPort p5 = createPort(st3, "ST-UF01", ChargerType.DC_ULTRA_FAST, ConnectorType.CCS2, "150", "50000", "4200", "3000");

        st1.setTotalSlots(3);
        st1.setAvailableSlots(3);
        st2.setTotalSlots(1);
        st2.setAvailableSlots(1);
        st3.setTotalSlots(1);
        st3.setAvailableSlots(1);
        stationRepository.saveAll(List.of(st1, st2, st3));

        // Seed 1 completed contract + 1 pending contract
        Contract completedContract = new Contract();
        completedContract.setUser(customer);
        completedContract.setVehicle(v2);
        completedContract.setStation(st1);
        completedContract.setStaff(staff1);
        completedContract.setStartTime(LocalDateTime.now().minusDays(4));
        completedContract.setEndTime(LocalDateTime.now().minusDays(2));
        completedContract.setActualReturnTime(LocalDateTime.now().minusDays(2));
        completedContract.setTotalPrice(new BigDecimal("900000"));
        completedContract.setRenterSignature("Nguyễn Thị Thùy");
        completedContract.setStaffSignature("Trần Văn Hùng");
        completedContract.setSignedAt(LocalDateTime.now().minusDays(4));
        completedContract.setStatus(ContractStatus.COMPLETED);
        completedContract = contractRepository.save(completedContract);

        Payment rentalPay = new Payment();
        rentalPay.setContract(completedContract);
        rentalPay.setPaymentType(PaymentType.RENTAL_CONTRACT);
        rentalPay.setMethod(PaymentMethod.E_WALLET);
        rentalPay.setAmount(new BigDecimal("900000"));
        rentalPay.setStatus(PaymentStatus.SUCCESS);
        rentalPay.setTransactionRef("TXN-CT-0001");
        paymentRepository.save(rentalPay);

        Payment depositPay = new Payment();
        depositPay.setContract(completedContract);
        depositPay.setPaymentType(PaymentType.DEPOSIT);
        depositPay.setMethod(PaymentMethod.E_WALLET);
        depositPay.setAmount(new BigDecimal("2000000"));
        depositPay.setStatus(PaymentStatus.REFUNDED);
        depositPay.setPaymentDate(LocalDateTime.now().minusDays(4));
        depositPay.setRefundDate(LocalDateTime.now().minusDays(2));
        depositPay.setTransactionRef("TXN-DP-0001");
        paymentRepository.save(depositPay);

        // Seed 1 completed charging booking + 1 confirmed charging booking
        Booking completedCharge = new Booking();
        completedCharge.setUser(customer);
        completedCharge.setStation(st1);
        completedCharge.setPort(p2);
        completedCharge.setVehicle(v2);
        completedCharge.setStaff(staff1);
        completedCharge.setVehiclePlate(v2.getPlateNumber());
        completedCharge.setStartTime(LocalDateTime.now().minusDays(3));
        completedCharge.setEndTime(LocalDateTime.now().minusDays(3).plusHours(1));
        completedCharge.setActualStartTime(LocalDateTime.now().minusDays(3));
        completedCharge.setActualEndTime(LocalDateTime.now().minusDays(3).plusMinutes(55));
        completedCharge.setStartBattery(new BigDecimal("25"));
        completedCharge.setEndBattery(new BigDecimal("88"));
        completedCharge.setEnergyConsumedKwh(new BigDecimal("32.5"));
        completedCharge.setEstimatedPrice(new BigDecimal("30000"));
        completedCharge.setIdleFee(BigDecimal.ZERO);
        completedCharge.setTotalPrice(new BigDecimal("155385"));
        completedCharge.setBookingStatus(BookingStatus.COMPLETED);
        completedCharge.setNotes("Sạc nhanh giữa hành trình");
        completedCharge = bookingRepository.save(completedCharge);

        Payment chargePay = new Payment();
        chargePay.setBooking(completedCharge);
        chargePay.setPaymentType(PaymentType.CHARGING_BOOKING);
        chargePay.setMethod(PaymentMethod.VNPAY);
        chargePay.setAmount(new BigDecimal("155385"));
        chargePay.setStatus(PaymentStatus.SUCCESS);
        chargePay.setTransactionRef("TXN-CH-0001");
        paymentRepository.save(chargePay);

        Booking upcomingCharge = new Booking();
        upcomingCharge.setUser(customer);
        upcomingCharge.setStation(st1);
        upcomingCharge.setPort(p1);
        upcomingCharge.setVehiclePlate("43A-777.99");
        upcomingCharge.setStartTime(LocalDateTime.now().plusHours(3));
        upcomingCharge.setEndTime(LocalDateTime.now().plusHours(4));
        upcomingCharge.setEstimatedPrice(new BigDecimal("15000"));
        upcomingCharge.setIdleFee(BigDecimal.ZERO);
        upcomingCharge.setBookingStatus(BookingStatus.CONFIRMED);
        upcomingCharge.setNotes("Lịch sạc sắp tới cho Staff test");
        bookingRepository.save(upcomingCharge);

        // Seed 1 review + 1 pending complaint in unified Feedback table & 1 maintenance record
        Feedback review = new Feedback();
        review.setContract(completedContract);
        review.setUser(customer);
        review.setType(FeedbackType.REVIEW);
        review.setCategory(FeedbackCategory.SERVICE);
        review.setStars(5);
        review.setComment("Xe chạy êm, nhân viên hỗ trợ nhanh chóng.");
        feedbackRepository.save(review);

        Feedback complaint = new Feedback();
        complaint.setContract(completedContract);
        complaint.setUser(customer);
        complaint.setStaff(staff1);
        complaint.setType(FeedbackType.COMPLAINT);
        complaint.setComment("Cần vệ sinh thêm nội thất trước khi giao xe");
        complaint.setStatus(ComplaintStatus.PENDING);
        feedbackRepository.save(complaint);

        Maintenance maint = new Maintenance();
        maint.setVehicle(v4);
        maint.setStation(st3);
        maint.setStaff(staff2);
        maint.setIssueDescription("Bảo dưỡng định kỳ 3000km");
        maint.setStatus(MaintenanceStatus.CLOSED);
        maint.setScheduledAt(LocalDateTime.now().minusDays(5));
        maint.setClosedAt(LocalDateTime.now().minusDays(4));
        maint.setRemarks("Đã kiểm tra hoàn tất");
        maintenanceRepository.save(maint);

        log.info("=== DEV SEED COMPLETE (admin@evr.com / tranhung.staff@evr.com / nguyenthuy@email.com | pass: password123) ===");
        log.info("Seeded {} stations, {} vehicles, {} ports, {} users",
                stationRepository.count(), vehicleRepository.count(), chargingPortRepository.count(), userRepository.count());
    }

    private Station createStation(String name, String address, String contact, String hours, double lat, double lng) {
        Station s = new Station();
        s.setName(name);
        s.setAddress(address);
        s.setContactNumber(contact);
        s.setOperatingHours(hours);
        s.setLatitude(lat);
        s.setLongitude(lng);
        s.setTotalSlots(0);
        s.setAvailableSlots(0);
        return stationRepository.save(s);
    }

    private Model createModel(String brand, String modelName, String type, String price, String features, String imageUrl) {
        Model m = new Model();
        m.setBrand(brand);
        m.setModelName(modelName);
        m.setVehicleType(type);
        m.setBasePrice(new BigDecimal(price));
        m.setFeatures(features);
        m.setImageUrl(imageUrl);
        return modelRepository.save(m);
    }

    private Vehicle createVehicle(Model model, Station station, String plate, String battery, String mileage, VehicleStatus status) {
        Vehicle v = new Vehicle();
        v.setModel(model);
        v.setStation(station);
        v.setPlateNumber(plate);
        v.setBatteryLevel(new BigDecimal(battery));
        v.setMileage(new BigDecimal(mileage));
        v.setStatus(status);
        return vehicleRepository.save(v);
    }

    private User createUser(String email, String name, String phone, UserRole role, Station station) {
        User u = new User();
        u.setEmail(email);
        u.setName(name);
        u.setPhone(phone);
        u.setPasswordHash(passwordEncoder.encode("password123"));
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        u.setEmailVerified(Boolean.TRUE);
        u.setStation(station);
        return userRepository.save(u);
    }

    private ChargingPort createPort(Station station, String code, ChargerType type, ConnectorType conn,
                                    String kw, String hourlyRate, String kwh, String idle) {
        ChargingPort p = new ChargingPort();
        p.setStation(station);
        p.setPortCode(code);
        p.setChargerType(type);
        p.setConnectorType(conn);
        p.setMaxPowerKw(new BigDecimal(kw));
        p.setHourlyRate(new BigDecimal(hourlyRate));
        p.setPricePerKwh(new BigDecimal(kwh));
        p.setIdleFeePerMinute(new BigDecimal(idle));
        p.setStatus(ChargingPortStatus.AVAILABLE);
        return chargingPortRepository.save(p);
    }
}
