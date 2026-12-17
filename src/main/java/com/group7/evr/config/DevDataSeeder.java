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
import java.sql.Date;
import java.time.LocalDate;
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
    private final VehicleConditionReportRepository reportRepository;
    private final VehicleDamageRepository vehicleDamageRepository;
    private final VehicleCleaningLogRepository cleaningLogRepository;
    private final ChargingPolicyConfigRepository chargingPolicyConfigRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        if (stationRepository.count() > 0) return;

        Station st1 = createStation("Chi Nhánh Hải Châu", "123 Bạch Đằng, Q. Hải Châu, Đà Nẵng", "0236123456", "06:00-23:00", 16.0678, 108.2208);
        Station st2 = createStation("Chi Nhánh Thanh Khê", "456 Điện Biên Phủ, Q. Thanh Khê, Đà Nẵng", "0236765432", "24/7", 16.0719, 108.1965);
        Station st3 = createStation("Chi Nhánh Sơn Trà", "789 Ngô Quyền, Q. Sơn Trà, Đà Nẵng", "0236345678", "24/7", 16.0793, 108.2305);

        Model vf5 = createModel("VinFast", "VF 5 Plus", "Compact SUV", "450000", "Màn hình 10 inch;ADAS;Sạc nhanh", "/images/model/vf5.png",
                "37.23", "TYPE_2,CCS2", "7.40", "60.00");
        Model vf8 = createModel("VinFast", "VF 8 Plus", "SUV", "950000", "Màn hình 15.6 inch;ADAS cấp 2+;Sạc nhanh DC 150kW", "/images/model/vf8.png",
                "87.70", "TYPE_2,CCS2", "11.00", "150.00");
        Model vf9 = createModel("VinFast", "VF 9 Plus", "Full-Size SUV", "1350000", "7 chỗ;Sạc nhanh DC 150kW;Cửa sổ trời Panorama", "/images/model/vf9.png",
                "123.00", "TYPE_2,CCS2", "11.00", "150.00");

        Vehicle v1 = createVehicle(vf8, st1, "43A-888.88", "95", "1200", VehicleStatus.AVAILABLE, 7);
        Vehicle v2 = createVehicle(vf5, st1, "43A-555.12", "88", "2400", VehicleStatus.AVAILABLE, 10);
        Vehicle v3 = createVehicle(vf9, st2, "43A-999.01", "92", "800", VehicleStatus.AVAILABLE, 5);
        Vehicle v4 = createVehicle(vf5, st3, "43A-333.45", "80", "3100", VehicleStatus.AVAILABLE, 4);
        Vehicle v5 = createVehicle(vf8, st1, "43A-666.88", "42", "1850", VehicleStatus.RENTED, 6);

        User admin = createUser("admin@evr.com", "Nguyễn Văn An", "0901234567", UserRole.ADMIN, null);
        User staff1 = createUser("tranhung.staff@evr.com", "Trần Văn Hùng", "0912345678", UserRole.STAFF, st1);
        User staff2 = createUser("phamhoang.staff@evr.com", "Phạm Văn Hoàng", "0934567890", UserRole.STAFF, st2);
        User customer = createUser("nguyenthuy@email.com", "Nguyễn Thị Thùy", "0978901234", UserRole.CUSTOMER, null);

        // Seed default configurable charging station policy in DB
        ChargingPolicyConfig defaultPolicy = new ChargingPolicyConfig();
        defaultPolicy.setPolicyKey("DEFAULT");
        chargingPolicyConfigRepository.save(defaultPolicy);

        ChargingPort p1 = createPort(st1, "HC-AC01", "Trụ AC Tiêu chuẩn 01", ChargerType.AC_STANDARD, ConnectorType.TYPE_2, "11", "15000", "3858", "1500", "50000", "1500");
        ChargingPort p2 = createPort(st1, "HC-DC01", "Trụ DC Sạc nhanh 01", ChargerType.DC_FAST, ConnectorType.CCS2, "60", "30000", "3858", "2000", "100000", "2000");
        ChargingPort p3 = createPort(st1, "HC-UF01", "Trụ DC Siêu nhanh 01", ChargerType.DC_ULTRA_FAST, ConnectorType.CCS2, "150", "50000", "4200", "3000", "150000", "3000");
        ChargingPort p4 = createPort(st2, "TK-DC01", "Trụ DC Nhanh Thanh Khê 01", ChargerType.DC_FAST, ConnectorType.CCS2, "60", "30000", "3858", "2000", "100000", "2000");
        ChargingPort p5 = createPort(st3, "ST-UF01", "Trụ DC Siêu nhanh Sơn Trà 01", ChargerType.DC_ULTRA_FAST, ConnectorType.CCS2, "150", "50000", "4200", "3000", "150000", "3000");

        st1.setTotalSlots(3);
        st1.setAvailableSlots(3);
        st2.setTotalSlots(1);
        st2.setAvailableSlots(1);
        st3.setTotalSlots(1);
        st3.setAvailableSlots(1);
        stationRepository.saveAll(List.of(st1, st2, st3));

        // Seed 1 ACTIVE rental contract for demo customer on v5 (VF 8 Plus, 42% battery) so customer can test EV charging registration immediately
        Contract activeRentalContract = new Contract();
        activeRentalContract.setUser(customer);
        activeRentalContract.setVehicle(v5);
        activeRentalContract.setStation(st1);
        activeRentalContract.setStaff(staff1);
        activeRentalContract.setStartTime(LocalDateTime.now().minusHours(6));
        activeRentalContract.setEndTime(LocalDateTime.now().plusDays(3));
        activeRentalContract.setTotalPrice(new BigDecimal("2850000"));
        activeRentalContract.setRenterSignature("Nguyễn Thị Thùy");
        activeRentalContract.setStaffSignature("Trần Văn Hùng");
        activeRentalContract.setSignedAt(LocalDateTime.now().minusHours(6));
        activeRentalContract.setStatus(ContractStatus.ACTIVE);
        contractRepository.save(activeRentalContract);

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

        // Seed 1 completed charging booking linked to completedContract & v2
        Booking completedCharge = new Booking();
        completedCharge.setRegistrationCode("CHG-DEMO-0001");
        completedCharge.setQrCodeToken("EVR-QR-DEMO0001");
        completedCharge.setQrUsed(Boolean.TRUE);
        completedCharge.setUser(customer);
        completedCharge.setStation(st1);
        completedCharge.setPort(p2);
        completedCharge.setVehicle(v2);
        completedCharge.setContract(completedContract);
        completedCharge.setStaff(staff1);
        completedCharge.setVehiclePlate(v2.getPlateNumber());
        completedCharge.setStartTime(LocalDateTime.now().minusDays(3));
        completedCharge.setEndTime(LocalDateTime.now().minusDays(3).plusHours(1));
        completedCharge.setCheckedInAt(LocalDateTime.now().minusDays(3));
        completedCharge.setActualStartTime(LocalDateTime.now().minusDays(3));
        completedCharge.setActualEndTime(LocalDateTime.now().minusDays(3).plusMinutes(55));
        completedCharge.setCurrentBatteryPercent(new BigDecimal("25"));
        completedCharge.setTargetBatteryPercent(new BigDecimal("88"));
        completedCharge.setStartBattery(new BigDecimal("25"));
        completedCharge.setEndBattery(new BigDecimal("88"));
        completedCharge.setEstimatedEnergyKwh(new BigDecimal("23.45"));
        completedCharge.setEnergyConsumedKwh(new BigDecimal("23.45"));
        completedCharge.setEnergyIsEstimated(Boolean.TRUE);
        completedCharge.setEffectivePowerKw(new BigDecimal("60.00"));
        completedCharge.setEstimatedChargingMinutes(30);
        completedCharge.setBookedDurationMinutes(60);
        completedCharge.setActualDurationMinutes(55);
        completedCharge.setSlotFee(new BigDecimal("30000"));
        completedCharge.setEstimatedEnergyFee(new BigDecimal("90470"));
        completedCharge.setActualEnergyFee(new BigDecimal("90470"));
        completedCharge.setDepositAmount(new BigDecimal("100000"));
        completedCharge.setPrepaidTotal(new BigDecimal("220470"));
        completedCharge.setRefundAmount(new BigDecimal("100000"));
        completedCharge.setEstimatedPrice(new BigDecimal("120470"));
        completedCharge.setIdleFee(BigDecimal.ZERO);
        completedCharge.setTotalPrice(new BigDecimal("120470"));
        completedCharge.setBookingStatus(BookingStatus.COMPLETED);
        completedCharge.setSessionStatus(ChargingSessionStatus.COMPLETED);
        completedCharge.setPaymentStatus(ChargingPaymentStatus.REFUNDED);
        completedCharge.setNotes("Sạc nhanh giữa hành trình (dữ liệu demo liên kết thực tế)");
        completedCharge = bookingRepository.save(completedCharge);

        Payment chargePay = new Payment();
        chargePay.setBooking(completedCharge);
        chargePay.setPaymentType(PaymentType.CHARGING_BOOKING);
        chargePay.setMethod(PaymentMethod.E_WALLET);
        chargePay.setAmount(new BigDecimal("120470"));
        chargePay.setStatus(PaymentStatus.SUCCESS);
        chargePay.setIsDemoTransaction(Boolean.TRUE);
        chargePay.setTransactionRef("DEMO-CH-0001");
        paymentRepository.save(chargePay);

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

        // Seed latest vehicle condition inspection reports so customers can inspect real condition before booking
        createConditionReport(v1, null, staff1, "95", "1200", ReportType.PRE_RENTAL,
                "Ngoại thất nguyên vẹn, lốp và phanh đạt chuẩn an toàn, nội thất đã khử khuẩn sạch sẽ, đầy đủ thẻ xe & cáp sạc.", 1);
        VehicleConditionReport v2PostReport = createConditionReport(v2, completedContract, staff1, "88", "2400", ReportType.POST_RENTAL,
                "Xe vận hành êm, nội thất sạch sẽ. Ghi nhận sẵn 1 vết xước nhẹ dài ~3cm ở cản trước bên phải (khách thuê mới không phải chịu trách nhiệm vết cũ này).", 2);
        createConditionReport(v3, null, staff2, "92", "800", ReportType.PRE_RENTAL,
                "Ngoại thất như mới 99%, cửa sổ trời Panorama & điều hòa 3 vùng hoạt động êm, đủ 7 ghế và bộ phụ kiện tiêu chuẩn.", 2);
        createConditionReport(v4, null, staff2, "80", "3100", ReportType.PRE_RENTAL,
                "Vừa hoàn tất bảo dưỡng định kỳ 3.000km, hệ thống pin & phanh ổn định, nội thất sạch sẽ.", 3);

        // Seed realistic active cosmetic damage on v2 (does NOT affect safety -> still AVAILABLE for rent!)
        VehicleDamage minorScratch = new VehicleDamage();
        minorScratch.setDamageCode("DMG-00001");
        minorScratch.setVehicle(v2);
        minorScratch.setInspectionReport(v2PostReport);
        minorScratch.setContract(completedContract);
        minorScratch.setCustomer(customer);
        minorScratch.setRecordedBy(staff1);
        minorScratch.setUpdatedBy(staff1);
        minorScratch.setOriginType(DamageOriginType.PRE_EXISTING);
        minorScratch.setLocation("Cản trước bên phải");
        minorScratch.setDescription("Vết xước sơn nhẹ dài ~3cm ở mép cản trước bên phải, không móp méo, không ảnh hưởng vận hành.");
        minorScratch.setSeverity(DamageSeverity.LOW);
        minorScratch.setAffectsSafety(Boolean.FALSE);
        minorScratch.setStatus(DamageStatus.PENDING_ACTION);
        minorScratch.setCustomerResponsible(Boolean.FALSE);
        minorScratch.setDetectedAt(LocalDateTime.now().minusDays(2));
        minorScratch.setRepairPlan("Lên kế hoạch dặm sơn đồng bộ vào đợt bảo dưỡng quý tới.");
        minorScratch.setEstimatedRepairCost(new BigDecimal("450000"));
        minorScratch.setNotes("Đã công khai cho khách xem trước khi đặt xe.");
        vehicleDamageRepository.save(minorScratch);

        v2.setDamageStatus(VehicleDamageStatus.PENDING_ACTION);
        v2.setOverallConditionNotes("Ngoại thất 95%, có 1 vết xước nhỏ ở cản trước phải đã lưu hồ sơ DMG-00001; nội thất sạch sẽ, pin tốt.");
        // Set v3 upcoming maintenance in 7 days to demonstrate maintenance alert
        v3.setMaintenanceCycleType(MaintenanceCycleType.EVERY_6_MONTHS);
        v3.setNextMaintenanceDate(Date.valueOf(LocalDate.now().plusDays(7)));
        v4.setMaintenanceCycleType(MaintenanceCycleType.BY_MILEAGE);
        v4.setMaintenanceIntervalKm(new BigDecimal("5000"));
        v4.setLastMaintenanceMileage(new BigDecimal("3000"));
        v4.setNextMaintenanceMileage(new BigDecimal("8000"));
        vehicleRepository.saveAll(List.of(v2, v3, v4));

        // Seed mandatory post-return cleaning log for completedContract on v2
        VehicleCleaningLog v2Cleaning = new VehicleCleaningLog();
        v2Cleaning.setVehicle(v2);
        v2Cleaning.setContract(completedContract);
        v2Cleaning.setStaff(staff1);
        v2Cleaning.setNotes("Đã rửa xe ngoại thất, hút bụi, lau ghế da, kiểm tra đủ cáp sạc và thẻ xe.");
        v2Cleaning.setStatus("COMPLETED");
        v2Cleaning.setCleanedAt(LocalDateTime.now().minusDays(2).plusHours(1));
        cleaningLogRepository.save(v2Cleaning);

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

    private Model createModel(String brand, String modelName, String type, String price, String features, String imageUrl,
                              String batteryCapacityKwh, String connectors, String maxAcKw, String maxDcKw) {
        Model m = new Model();
        m.setBrand(brand);
        m.setModelName(modelName);
        m.setVehicleType(type);
        m.setBasePrice(new BigDecimal(price));
        m.setFeatures(features);
        m.setImageUrl(imageUrl);
        m.setBatteryCapacityKwh(new BigDecimal(batteryCapacityKwh));
        m.setSupportedConnectorTypes(connectors);
        m.setMaxAcPowerKw(new BigDecimal(maxAcKw));
        m.setMaxDcPowerKw(new BigDecimal(maxDcKw));
        return modelRepository.save(m);
    }

    private Vehicle createVehicle(Model model, Station station, String plate, String battery, String mileage,
                                  VehicleStatus status, int daysSinceMaintenance) {
        Vehicle v = new Vehicle();
        v.setModel(model);
        v.setStation(station);
        v.setPlateNumber(plate);
        v.setBatteryLevel(new BigDecimal(battery));
        v.setMileage(new BigDecimal(mileage));
        v.setStatus(status);
        v.setDamageStatus(VehicleDamageStatus.NO_DAMAGE);
        v.setOverallConditionNotes("Ngoại thất & nội thất đạt chuẩn vận hành EVR Fleet.");
        v.setMaintenanceCycleType(MaintenanceCycleType.EVERY_6_MONTHS);
        v.setLastMaintenanceDate(Date.valueOf(LocalDate.now().minusDays(daysSinceMaintenance)));
        v.setLastMaintenanceMileage(new BigDecimal(mileage));
        v.setNextMaintenanceDate(Date.valueOf(LocalDate.now().minusDays(daysSinceMaintenance).plusMonths(6)));
        return vehicleRepository.save(v);
    }

    private VehicleConditionReport createConditionReport(Vehicle vehicle, Contract contract, User staff, String battery,
                                       String mileage, ReportType reportType, String description, int daysAgo) {
        VehicleConditionReport report = new VehicleConditionReport();
        report.setVehicle(vehicle);
        report.setContract(contract);
        report.setStaff(staff);
        report.setBattery(new BigDecimal(battery));
        report.setMileage(new BigDecimal(mileage));
        report.setReportType(reportType);
        report.setDamageDescription(description);
        report.setExteriorNotes("Đã kiểm tra toàn bộ thân vỏ, đèn pha, gương chiếu hậu.");
        report.setInteriorNotes("Nội thất sạch sẽ, không mùi, điều hòa và màn hình hoạt động bình thường.");
        report.setCriticalPartsNotes("Phanh, lốp, cổng sạc và bộ phụ kiện đầy đủ.");
        report.setReportTime(LocalDateTime.now().minusDays(daysAgo));
        return reportRepository.save(report);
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

    private ChargingPort createPort(Station station, String code, String portName, ChargerType type, ConnectorType conn,
                                    String kw, String hourlyRate, String kwh, String idle, String deposit, String lateFee) {
        ChargingPort p = new ChargingPort();
        p.setStation(station);
        p.setPortCode(code);
        p.setPortName(portName);
        p.setChargerType(type);
        p.setConnectorType(conn);
        p.setMaxPowerKw(new BigDecimal(kw));
        p.setHourlyRate(new BigDecimal(hourlyRate));
        p.setPricePerKwh(new BigDecimal(kwh));
        p.setIdleFeePerMinute(new BigDecimal(idle));
        p.setDepositAmount(new BigDecimal(deposit));
        p.setOvertimeGraceMinutes(15);
        p.setLateArrivalFeePerMinute(new BigDecimal(lateFee));
        p.setStatus(ChargingPortStatus.AVAILABLE);
        p.setNotes("Cấu hình demo chuẩn theo bảng giá EVR Fleet");
        return chargingPortRepository.save(p);
    }
}
