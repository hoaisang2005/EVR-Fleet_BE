-- EVR Fleet Seed Data (Revised Domain Logic — 15 Entities:
--   Vehicle Rental   -> Contract (direct, no vehicle booking step)
--   Charging Station -> ChargingPort + Booking
--   Unified Payment  -> Payment (RENTAL_CONTRACT | CHARGING_BOOKING | DEPOSIT + RefundDate)
--   Unified Feedback -> Feedback (REVIEW | COMPLAINT with admin response fields)

INSERT INTO Station (name, address, contactNumber, totalSlots, AvailableSlots, operatingHours, latitude, longitude)
VALUES
  (N'Chi Nhánh Hải Châu',
   N'123 Bạch Đằng, Phường Hải Châu 1, Quận Hải Châu, Đà Nẵng',
   '0236123456', 4, 4, '07:00-22:00', 16.0678, 108.2208),

  (N'Chi Nhánh Thanh Khê',
   N'456 Điện Biên Phủ, Phường Chính Gián, Quận Thanh Khê, Đà Nẵng',
   '0236765432', 3, 3, '07:00-22:00', 16.0719, 108.1965),

  (N'Chi Nhánh Sơn Trà',
   N'789 Ngô Quyền, Phường An Hải Bắc, Quận Sơn Trà, Đà Nẵng',
   '0236345678', 3, 3, '06:30-22:30', 16.0793, 108.2305),

  (N'Chi Nhánh Liên Chiểu',
   N'321 Nguyễn Lương Bằng, Phường Hòa Khánh Bắc, Quận Liên Chiểu, Đà Nẵng',
   '0236987654', 3, 3, '07:00-22:00', 16.0757, 108.1506);

INSERT INTO Model (brand, modelName, vehicleType, basePrice, features)
VALUES
  ('VinFast', 'VF 5 Plus', 'Car', 450000, N'Màn hình cảm ứng 10 inch;Hệ thống hỗ trợ lái ADAS;Sạc nhanh;Kết nối thông minh'),
  ('VinFast', 'VF 6', 'Car', 550000, N'Màn hình cảm ứng 12.9 inch;ADAS nâng cao;Sạc nhanh;Ghế da cao cấp;Cửa sổ trời Panorama'),
  ('VinFast', 'VF 7', 'Car', 650000, N'Màn hình cảm ứng 12.9 inch;ADAS cấp 2;Sạc nhanh DC;Ghế chỉnh điện;Âm thanh 8 loa'),
  ('VinFast', 'VF 8', 'Car', 950000, N'Màn hình cảm ứng 15.6 inch;ADAS cấp 2+;Sạc nhanh DC 150kW;Ghế massage;Âm thanh 11 loa;Cốp điện'),
  ('VinFast', 'VF 9', 'Car', 1350000, N'Màn hình cảm ứng 15.6 inch;ADAS cấp 2+;Sạc nhanh DC 150kW;7 chỗ ngồi;Ghế massage;Âm thanh 13 loa;Cửa sổ trời Panorama;Hệ thống treo khí nén'),
  ('VinFast', 'VF e34', 'Car', 350000, N'Màn hình cảm ứng 10 inch;Hệ thống an toàn cơ bản;Sạc AC;Kết nối Bluetooth');

SET IDENTITY_INSERT Users ON;
INSERT INTO Users (UserID, Address, CreatedAt, DateOfBirth, Email, EmailVerified, VerifiedAt, LicenseImage, Name, PasswordHash, PersonalIdImage, Phone, Role, Status, StationID)
VALUES
(1, N'123 Nguyễn Huệ, Quận 1, TP.HCM', '2024-01-01 08:00:00', '1980-01-15', 'admin@evr.com', 1, '2024-01-01 08:00:00', NULL, N'Nguyễn Văn An', '$2a$12$yJ8LYmndRx7gLsEJk1epj.ssi/z5aANNF6NMzsXU5YEs181lxXMqy', 'admin_id.jpg', '0901234567', 'ADMIN', 'ACTIVE', NULL),
(2, N'456 Lê Lợi, Quận 1, TP.HCM', '2024-01-02 09:00:00', '1990-03-20', 'tranhung.staff@evr.com', 1, '2024-01-01 08:00:00', 'tranhung_license.jpg', N'Trần Văn Hùng', '$2a$12$yJ8LYmndRx7gLsEJk1epj.ssi/z5aANNF6NMzsXU5YEs181lxXMqy', 'tranhung_id.jpg', '0912345678', 'STAFF', 'ACTIVE', 1),
(3, N'789 Hai Bà Trưng, Quận 3, TP.HCM', '2024-01-03 09:00:00', '1992-05-15', 'lethimai.staff@evr.com', 1, '2024-01-01 08:00:00', 'lethimai_license.jpg', N'Lê Thị Mai', '$2a$12$yJ8LYmndRx7gLsEJk1epj.ssi/z5aANNF6NMzsXU5YEs181lxXMqy', 'lethimai_id.jpg', '0923456789', 'STAFF', 'ACTIVE', 1),
(4, N'321 Trần Hưng Đạo, Quận 5, TP.HCM', '2024-01-04 09:00:00', '1988-07-10', 'phamhoang.staff@evr.com', 1, '2024-01-01 08:00:00', 'phamhoang_license.jpg', N'Phạm Văn Hoàng', '$2a$12$yJ8LYmndRx7gLsEJk1epj.ssi/z5aANNF6NMzsXU5YEs181lxXMqy', 'phamhoang_id.jpg', '0934567890', 'STAFF', 'ACTIVE', 2),
(5, N'654 Võ Văn Tần, Quận 3, TP.HCM', '2024-01-05 09:00:00', '1991-09-25', 'vothilan.staff@evr.com', 1, '2024-01-01 08:00:00', 'vothilan_license.jpg', N'Võ Thị Lan', '$2a$12$yJ8LYmndRx7gLsEJk1epj.ssi/z5aANNF6NMzsXU5YEs181lxXMqy', 'vothilan_id.jpg', '0945678901', 'STAFF', 'ACTIVE', 2),
(6, N'147 Pasteur, Quận 1, TP.HCM', '2024-01-06 09:00:00', '1989-11-30', 'hoangminh.staff@evr.com', 1, '2024-01-01 08:00:00', 'hoangminh_license.jpg', N'Hoàng Văn Minh', '$2a$12$yJ8LYmndRx7gLsEJk1epj.ssi/z5aANNF6NMzsXU5YEs181lxXMqy', 'hoangminh_id.jpg', '0956789012', 'STAFF', 'ACTIVE', 3),
(7, N'258 Điện Biên Phủ, Quận Bình Thạnh, TP.HCM', '2024-01-07 09:00:00', '1993-12-05', 'dothiphuong.staff@evr.com', 1, '2024-01-01 08:00:00', 'dothiphuong_license.jpg', N'Đỗ Thị Phương', '$2a$12$yJ8LYmndRx7gLsEJk1epj.ssi/z5aANNF6NMzsXU5YEs181lxXMqy', 'dothiphuong_id.jpg', '0967890123', 'STAFF', 'ACTIVE', 4),
(8, N'369 Lý Thường Kiệt, Quận 10, TP.HCM', '2024-01-10 10:00:00', '1995-02-14', 'nguyenthuy@email.com', 1, '2024-01-01 08:00:00', 'nguyenthuy_license.jpg', N'Nguyễn Thị Thùy', '$2a$12$yJ8LYmndRx7gLsEJk1epj.ssi/z5aANNF6NMzsXU5YEs181lxXMqy', 'nguyenthuy_id.jpg', '0978901234', 'CUSTOMER', 'ACTIVE', NULL),
(9, N'741 Nguyễn Thị Minh Khai, Quận 3, TP.HCM', '2024-01-11 10:00:00', '1996-04-20', 'trankien@email.com', 1, '2024-01-01 08:00:00', 'trankien_license.jpg', N'Trần Văn Kiên', '$2a$12$yJ8LYmndRx7gLsEJk1epj.ssi/z5aANNF6NMzsXU5YEs181lxXMqy', 'trankien_id.jpg', '0989012345', 'CUSTOMER', 'ACTIVE', NULL),
(10, N'852 Cách Mạng Tháng 8, Quận Tân Bình, TP.HCM', '2024-01-12 10:00:00', '1997-06-15', 'phamhoa@email.com', 1, '2024-01-01 08:00:00', 'phamhoa_license.jpg', N'Phạm Thị Hoa', '$2a$12$yJ8LYmndRx7gLsEJk1epj.ssi/z5aANNF6NMzsXU5YEs181lxXMqy', 'phamhoa_id.jpg', '0990123456', 'CUSTOMER', 'ACTIVE', NULL),
(11, N'963 Hoàng Văn Thụ, Quận Phú Nhuận, TP.HCM', '2024-01-13 10:00:00', '1994-08-22', 'leductuan@email.com', 1, '2024-01-01 08:00:00', 'leductuan_license.jpg', N'Lê Đức Tuấn', '$2a$12$yJ8LYmndRx7gLsEJk1epj.ssi/z5aANNF6NMzsXU5YEs181lxXMqy', 'leductuan_id.jpg', '0901112233', 'CUSTOMER', 'ACTIVE', NULL),
(12, N'159 Phan Đăng Lưu, Quận Bình Thạnh, TP.HCM', '2024-01-14 10:00:00', '1998-10-18', 'vuthilinh@email.com', 1, '2024-01-01 08:00:00', 'vuthilinh_license.jpg', N'Vũ Thị Linh', '$2a$12$yJ8LYmndRx7gLsEJk1epj.ssi/z5aANNF6NMzsXU5YEs181lxXMqy', 'vuthilinh_id.jpg', '0912223344', 'CUSTOMER', 'ACTIVE', NULL),
(13, N'357 Võ Thị Sáu, Quận 3, TP.HCM', '2024-01-15 10:00:00', '1993-03-25', 'buivannam@email.com', 1, '2024-01-15 10:00:00', 'buivannam_license.jpg', N'Bùi Văn Nam', '$2a$12$yJ8LYmndRx7gLsEJk1epj.ssi/z5aANNF6NMzsXU5YEs181lxXMqy', 'buivannam_id.jpg', '0923334455', 'CUSTOMER', 'SUSPENDED', NULL);
SET IDENTITY_INSERT Users OFF;

INSERT INTO Vehicle (ModelID, StationID, plateNumber, batteryLevel, mileage, status, lastMaintenanceDate)
VALUES
  (1, 1, '51A-12345', 90, 1200, 'AVAILABLE', '2025-01-05'),
  (1, 1, '51B-67890', 85, 800, 'AVAILABLE', '2025-01-10'),
  (1, 1, '51C-11111', 70, 2500, 'AVAILABLE', '2024-12-20'),
  (2, 1, '51D-22222', 95, 500, 'AVAILABLE', '2025-02-01'),
  (2, 1, '51E-33333', 88, 1500, 'AVAILABLE', '2025-01-25'),
  (3, 1, '51F-44444', 92, 1000, 'AVAILABLE', '2025-01-15'),
  (3, 1, '51G-55555', 60, 3000, 'MAINTENANCE', '2025-02-05'),
  (4, 2, '51H-66666', 100, 300, 'AVAILABLE', '2025-02-08'),
  (4, 2, '51K-77777', 78, 1800, 'AVAILABLE', '2025-01-20'),
  (4, 2, '51L-88888', 85, 1200, 'AVAILABLE', '2025-01-28'),
  (5, 3, '51M-99999', 90, 2000, 'AVAILABLE', '2025-01-30'),
  (5, 3, '51N-10101', 95, 800, 'AVAILABLE', '2025-02-03'),
  (6, 4, '51P-12121', 80, 4000, 'AVAILABLE', '2024-12-15'),
  (6, 4, '51S-13131', 88, 2200, 'AVAILABLE', '2025-01-18'),
  (6, 4, '51T-14141', 75, 3500, 'AVAILABLE', '2025-01-22');

-- Charging Ports across 4 Da Nang Stations
INSERT INTO ChargingPort (StationID, PortCode, ChargerType, ConnectorType, MaxPowerKw, HourlyRate, PricePerKwh, IdleFeePerMinute, DepositAmount, OvertimeGraceMinutes, Status, CreatedAt)
VALUES
  (1, N'HC-AC01', 'AC_STANDARD', 'TYPE_2', 11.00, 15000.00, 3858.00, 1500.00, 50000.00, 10, 'AVAILABLE', '2025-01-01 08:00:00'),
  (1, N'HC-DC01', 'DC_FAST', 'CCS2', 60.00, 30000.00, 3858.00, 2000.00, 80000.00, 10, 'AVAILABLE', '2025-01-01 08:00:00'),
  (1, N'HC-DC02', 'DC_FAST', 'CCS2', 60.00, 30000.00, 3858.00, 2000.00, 80000.00, 10, 'AVAILABLE', '2025-01-01 08:00:00'),
  (1, N'HC-UF01', 'DC_ULTRA_FAST', 'CCS2', 150.00, 50000.00, 4200.00, 3000.00, 100000.00, 10, 'AVAILABLE', '2025-01-01 08:00:00'),
  (2, N'TK-AC01', 'AC_STANDARD', 'TYPE_2', 11.00, 15000.00, 3858.00, 1500.00, 50000.00, 10, 'AVAILABLE', '2025-01-01 08:00:00'),
  (2, N'TK-DC01', 'DC_FAST', 'CCS2', 60.00, 30000.00, 3858.00, 2000.00, 80000.00, 10, 'AVAILABLE', '2025-01-01 08:00:00'),
  (2, N'TK-UF01', 'DC_ULTRA_FAST', 'CCS2', 150.00, 50000.00, 4200.00, 3000.00, 100000.00, 10, 'AVAILABLE', '2025-01-01 08:00:00'),
  (3, N'ST-AC01', 'AC_STANDARD', 'TYPE_2', 11.00, 15000.00, 3858.00, 1500.00, 50000.00, 10, 'AVAILABLE', '2025-01-01 08:00:00'),
  (3, N'ST-DC01', 'DC_FAST', 'CCS2', 60.00, 30000.00, 3858.00, 2000.00, 80000.00, 10, 'AVAILABLE', '2025-01-01 08:00:00'),
  (3, N'ST-UF01', 'DC_ULTRA_FAST', 'CCS2', 150.00, 50000.00, 4200.00, 3000.00, 100000.00, 10, 'AVAILABLE', '2025-01-01 08:00:00'),
  (4, N'LC-AC01', 'AC_STANDARD', 'TYPE_2', 11.00, 15000.00, 3858.00, 1500.00, 50000.00, 10, 'AVAILABLE', '2025-01-01 08:00:00'),
  (4, N'LC-DC01', 'DC_FAST', 'CCS2', 60.00, 30000.00, 3858.00, 2000.00, 80000.00, 10, 'AVAILABLE', '2025-01-01 08:00:00'),
  (4, N'LC-UF01', 'DC_ULTRA_FAST', 'CCS2', 150.00, 50000.00, 4200.00, 3000.00, 100000.00, 10, 'AVAILABLE', '2025-01-01 08:00:00');

-- Direct Vehicle Rental Contracts (no Vehicle Booking table!)
INSERT INTO Contract (UserID, VehicleID, StationID, StaffID, StartTime, EndTime, TotalPrice, RenterSignature, StaffSignature, SignedAt, CreatedAt, Status)
VALUES
  (8, 1, 1, 2, '2025-01-15 08:00:00', '2025-01-17 18:00:00', 2700000, N'Chữ ký Nguyễn Thị Thùy', N'Chữ ký Trần Văn Hùng', '2025-01-15 08:00:00', '2025-01-14 10:00:00', 'COMPLETED'),
  (9, 4, 1, 3, '2025-01-20 09:00:00', '2025-01-22 17:00:00', 3300000, N'Chữ ký Trần Văn Kiên', N'Chữ ký Lê Thị Mai', '2025-01-20 09:00:00', '2025-01-19 10:00:00', 'COMPLETED'),
  (10, 3, 1, 2, '2025-02-10 07:00:00', '2025-02-12 19:00:00', 3900000, N'Chữ ký Phạm Thị Hoa', N'Chữ ký Trần Văn Hùng', '2025-02-10 07:00:00', '2025-02-09 10:00:00', 'ACTIVE'),
  (11, 10, 2, 4, '2025-02-11 10:00:00', '2025-02-13 10:00:00', 3800000, N'Chữ ký Lê Đức Tuấn', N'Chữ ký Phạm Văn Hoàng', '2025-02-11 10:00:00', '2025-02-10 10:00:00', 'ACTIVE'),
  (12, 11, 3, 6, '2025-01-25 08:30:00', '2025-01-28 20:00:00', 8100000, N'Chữ ký Vũ Thị Linh', N'Chữ ký Hoàng Văn Minh', '2025-01-25 08:30:00', '2025-01-24 10:00:00', 'COMPLETED'),
  (13, 15, 4, 7, '2025-02-09 06:00:00', '2025-02-14 18:00:00', 3150000, N'Chữ ký Bùi Văn Nam', N'Chữ ký Đỗ Thị Phương', '2025-02-09 06:00:00', '2025-02-08 10:00:00', 'ACTIVE'),
  (8, 5, 1, 3, '2025-02-15 09:00:00', '2025-02-18 17:00:00', 3300000, NULL, NULL, NULL, '2025-02-14 09:00:00', 'PENDING'),
  (9, 8, 2, 5, '2025-02-16 08:00:00', '2025-02-19 20:00:00', 5700000, NULL, NULL, NULL, '2025-02-15 08:00:00', 'PENDING'),
  (10, 6, 1, 2, '2025-01-10 10:00:00', '2025-01-13 18:00:00', 3900000, NULL, NULL, NULL, '2025-01-09 10:00:00', 'CANCELLED'),
  (11, 13, 4, 7, '2025-01-05 07:00:00', '2025-01-08 19:00:00', 2100000, N'Chữ ký Lê Đức Tuấn', N'Chữ ký Đỗ Thị Phương', '2025-01-05 07:00:00', '2025-01-04 10:00:00', 'COMPLETED'),
  -- Additional sample contracts for testing check-in, counter signing, and customer rental history
  (8, 2, 1, 2, '2026-12-14 08:00:00', '2026-12-16 18:00:00', 1350000, NULL, NULL, NULL, '2026-12-13 09:00:00', 'PENDING'),
  (9, 4, 1, 2, '2026-12-14 09:00:00', '2026-12-17 17:00:00', 2200000, NULL, NULL, NULL, '2026-12-13 09:30:00', 'PENDING'),
  (10, 6, 1, 2, '2026-12-15 08:00:00', '2026-12-18 18:00:00', 2600000, NULL, NULL, NULL, '2026-12-13 10:00:00', 'PENDING'),
  (11, 5, 1, 3, '2026-12-16 07:30:00', '2026-12-18 19:00:00', 1650000, NULL, NULL, NULL, '2026-12-13 10:30:00', 'PENDING'),
  (12, 9, 2, 4, '2026-12-15 09:00:00', '2026-12-17 18:00:00', 2850000, NULL, NULL, NULL, '2026-12-13 11:00:00', 'PENDING'),
  (8, 12, 3, 6, '2026-12-17 08:00:00', '2026-12-19 20:00:00', 4050000, NULL, NULL, NULL, '2026-12-13 11:30:00', 'PENDING'),
  (8, 1, 1, 2, '2026-12-12 08:00:00', '2026-12-15 18:00:00', 1800000, N'Chữ ký Nguyễn Thị Thùy', N'Chữ ký Trần Văn Hùng', '2026-12-12 08:00:00', '2026-12-11 14:00:00', 'ACTIVE'),
  (12, 14, 4, 7, '2026-12-15 10:00:00', '2026-12-17 16:00:00', 1050000, NULL, NULL, NULL, '2026-12-13 12:00:00', 'PENDING');

-- Charging Station Bookings (Booking is dedicated to Charging Ports)
INSERT INTO Booking (UserID, StationID, PortID, VehicleID, StaffID, VehiclePlate, StartTime, EndTime, ActualStartTime, ActualEndTime, StartBattery, EndBattery, EnergyConsumedKwh, EstimatedPrice, IdleFee, TotalPrice, BookingStatus, Notes, CreatedAt)
VALUES
  (8, 1, 2, 1, 2, N'51A-12345', '2025-01-16 10:00:00', '2025-01-16 11:00:00', '2025-01-16 10:02:00', '2025-01-16 10:58:00', 25.00, 88.00, 32.50, 30000, 0, 155385, 'COMPLETED', N'Sạc nhanh DC giữa hành trình', '2025-01-16 08:30:00'),
  (9, 1, 4, NULL, 3, N'43A-88999', '2025-01-21 14:00:00', '2025-01-21 15:00:00', '2025-01-21 14:00:00', '2025-01-21 14:55:00', 18.00, 92.00, 48.00, 50000, 0, 251600, 'COMPLETED', N'Xe điện cá nhân VinFast VF 8', '2025-01-21 12:00:00'),
  (10, 2, 6, 10, 4, N'51L-88888', '2025-02-12 09:00:00', '2025-02-12 10:30:00', '2025-02-12 09:05:00', NULL, 30.00, NULL, NULL, 45000, 0, NULL, 'CHARGING', N'Đang sạc tại Thanh Khê', '2025-02-12 08:00:00'),
  (11, 3, 9, NULL, NULL, N'43A-55667', '2025-02-18 15:00:00', '2025-02-18 16:00:00', NULL, NULL, NULL, NULL, NULL, 30000, 0, NULL, 'CONFIRMED', N'Đặt trước trụ sạc nhanh', '2025-02-17 18:00:00'),
  (12, 4, 12, 13, 7, N'51P-12121', '2025-01-26 16:00:00', '2025-01-26 17:00:00', '2025-01-26 16:00:00', '2025-01-26 17:20:00', 20.00, 95.00, 36.00, 30000, 10000, 188888, 'COMPLETED', N'Sạc đầy + quá giờ 5 phút', '2025-01-26 14:00:00');

-- Unified Payments (supporting RENTAL_CONTRACT, CHARGING_BOOKING, and DEPOSIT)
INSERT INTO Payment (ContractID, BookingID, PaymentType, Method, Amount, PaymentDate, RefundDate, Status, TransactionRef)
VALUES
  (1, NULL, 'RENTAL_CONTRACT', 'E_WALLET', 2700000, '2025-01-15 08:00:00', NULL, 'SUCCESS', N'TXN-CT-0001'),
  (1, NULL, 'DEPOSIT', 'E_WALLET', 2000000, '2025-01-15 08:00:00', '2025-01-17 18:30:00', 'REFUNDED', N'TXN-DP-0001'),
  (2, NULL, 'RENTAL_CONTRACT', 'CARD', 3300000, '2025-01-20 09:00:00', NULL, 'SUCCESS', N'TXN-CT-0002'),
  (3, NULL, 'RENTAL_CONTRACT', 'E_WALLET', 3900000, '2025-02-10 07:00:00', NULL, 'SUCCESS', N'TXN-CT-0003'),
  (3, NULL, 'DEPOSIT', 'E_WALLET', 2000000, '2025-02-10 07:00:00', NULL, 'HELD', N'TXN-DP-0003'),
  (4, NULL, 'RENTAL_CONTRACT', 'CARD', 3800000, '2025-02-11 10:00:00', NULL, 'SUCCESS', N'TXN-CT-0004'),
  (5, NULL, 'RENTAL_CONTRACT', 'CARD', 8100000, '2025-01-25 08:30:00', NULL, 'SUCCESS', N'TXN-CT-0005'),
  (6, NULL, 'RENTAL_CONTRACT', 'CASH', 3150000, '2025-02-09 06:00:00', NULL, 'SUCCESS', N'TXN-CT-0006'),
  (7, NULL, 'RENTAL_CONTRACT', 'E_WALLET', 1650000, '2025-02-15 09:00:00', NULL, 'PENDING', N'TXN-CT-0007'),
  (7, NULL, 'DEPOSIT', 'E_WALLET', 2000000, '2025-02-14 09:15:00', NULL, 'HELD', N'TXN-DP-0007'),
  (11, NULL, 'DEPOSIT', 'E_WALLET', 2000000, '2026-12-13 09:05:00', NULL, 'HELD', N'TXN-DP-0011'),
  (12, NULL, 'DEPOSIT', 'CARD', 2000000, '2026-12-13 09:35:00', NULL, 'HELD', N'TXN-DP-0012'),
  (13, NULL, 'DEPOSIT', 'E_WALLET', 2000000, '2026-12-13 10:05:00', NULL, 'HELD', N'TXN-DP-0013'),
  (14, NULL, 'DEPOSIT', 'CARD', 1500000, '2026-12-13 10:35:00', NULL, 'HELD', N'TXN-DP-0014'),
  (15, NULL, 'DEPOSIT', 'E_WALLET', 3000000, '2026-12-13 11:05:00', NULL, 'HELD', N'TXN-DP-0015'),
  (16, NULL, 'DEPOSIT', 'CARD', 3000000, '2026-12-13 11:35:00', NULL, 'HELD', N'TXN-DP-0016'),
  (17, NULL, 'RENTAL_CONTRACT', 'E_WALLET', 1800000, '2026-12-12 08:00:00', NULL, 'SUCCESS', N'TXN-CT-0017'),
  (17, NULL, 'DEPOSIT', 'E_WALLET', 2000000, '2026-12-12 08:00:00', NULL, 'HELD', N'TXN-DP-0017'),
  (18, NULL, 'DEPOSIT', 'CASH', 1500000, '2026-12-13 12:05:00', NULL, 'HELD', N'TXN-DP-0018'),
  (NULL, 1, 'CHARGING_BOOKING', 'E_WALLET', 155385, '2025-01-16 11:00:00', NULL, 'SUCCESS', N'TXN-CH-0001'),
  (NULL, 2, 'CHARGING_BOOKING', 'VNPAY', 251600, '2025-01-21 15:00:00', NULL, 'SUCCESS', N'TXN-CH-0002'),
  (NULL, 5, 'CHARGING_BOOKING', 'CARD', 188888, '2025-01-26 17:25:00', NULL, 'SUCCESS', N'TXN-CH-0005');

-- Unified Feedback (both Customer Reviews [REVIEW] and Complaints [COMPLAINT])
INSERT INTO Feedback (ContractID, UserID, StaffID, FeedbackType, Category, Stars, Comment, Status, CreatedAt)
VALUES
  (1, 8, NULL, 'REVIEW', 'SERVICE', 5, N'Dịch vụ tuyệt vời, nhân viên nhiệt tình. Xe chạy êm và tiết kiệm pin.', NULL, '2025-01-17 18:30:00'),
  (2, 9, NULL, 'REVIEW', 'VEHICLE', 4, N'Xe đẹp và hiện đại, tuy nhiên giao xe hơi chậm.', NULL, '2025-01-22 17:30:00'),
  (5, 12, NULL, 'REVIEW', 'SERVICE', 5, N'Rất hài lòng với dịch vụ thuê xe. Sẽ quay lại lần sau!', NULL, '2025-01-28 20:30:00'),
  (10, 11, NULL, 'REVIEW', 'SERVICE', 3, N'Xe hơi bẩn, cần vệ sinh kỹ hơn trước khi giao cho khách.', NULL, '2025-01-08 19:30:00'),
  (1, 8, NULL, 'REVIEW', 'VEHICLE', 5, N'Xe được bảo dưỡng tốt, không có vấn đề gì.', NULL, '2025-01-17 19:00:00'),
  (1, 8, 2, 'COMPLAINT', NULL, NULL, N'Xe có vết trầy xước nhỏ ở cửa sau bên trái', 'RESOLVED', '2025-01-15 08:30:00'),
  (2, 9, 3, 'COMPLAINT', NULL, NULL, N'Giao xe chậm 30 phút so với giờ hẹn', 'RESOLVED', '2025-01-20 09:30:00'),
  (3, 10, 2, 'COMPLAINT', NULL, NULL, N'Pin xe không đủ 100% như cam kết', 'PENDING', '2025-02-10 07:30:00'),
  (5, 12, 6, 'COMPLAINT', NULL, NULL, N'Hệ thống điều hòa không hoạt động tốt', 'RESOLVED', '2025-01-25 10:00:00'),
  (10, 11, 7, 'COMPLAINT', NULL, NULL, N'Nội thất xe chưa được vệ sinh sạch sẽ', 'RESOLVED', '2025-01-05 08:00:00');

INSERT INTO IssueReport (VehicleID, UserID, StationID, issueCategory, priority, description, photos, status, reportedAt)
VALUES
  (1, 8, 1, 'MECHANICAL', 'LOW', N'Có tiếng kêu nhẹ ở động cơ khi tăng tốc', '["issue_51a12345_1.jpg","issue_51a12345_2.jpg"]', 'RESOLVED', '2025-01-16 14:00:00'),
  (4, 9, 1, 'ELECTRICAL', 'MEDIUM', N'Pin sụt nhanh hơn bình thường, chỉ chạy được 200km thay vì 300km', '["issue_51d22222_1.jpg"]', 'OPEN', '2025-01-21 11:00:00'),
  (10, 11, 2, 'COSMETIC', 'LOW', N'Nội thất bẩn, có vết bẩn trên ghế sau', '[]', 'RESOLVED', '2025-02-11 11:30:00'),
  (11, 12, 3, 'ELECTRICAL', 'HIGH', N'Hệ thống điều hòa không hoạt động', '["issue_51m99999_1.jpg"]', 'RESOLVED', '2025-01-26 09:00:00'),
  (15, 13, 4, 'MECHANICAL', 'MEDIUM', N'Phanh hơi mềm, cần kiểm tra', '["issue_51t14141_1.jpg"]', 'OPEN', '2025-02-10 08:00:00');

INSERT INTO Maintenance (VehicleID, StationID, StaffID, issueDescription, status, scheduledAt, closedAt, remarks)
VALUES
  (1, 1, 2, N'Kiểm tra tiếng động cơ bất thường', 'CLOSED', '2025-01-17 08:00:00', '2025-01-17 10:30:00', N'Đã bôi trơn các bộ phận, tiếng động đã hết'),
  (4, 1, 3, N'Kiểm tra sức khỏe pin, cân bằng cell pin', 'IN_PROGRESS', '2025-02-12 09:00:00', NULL, N'Đang chờ thiết bị kiểm tra chuyên dụng'),
  (7, 1, 2, N'Bảo dưỡng định kỳ 3000km', 'CLOSED', '2025-02-05 08:00:00', '2025-02-05 16:00:00', N'Đã thay dầu phanh, kiểm tra toàn bộ hệ thống'),
  (10, 2, 4, N'Vệ sinh nội thất và ngoại thất', 'CLOSED', '2025-02-11 14:00:00', '2025-02-11 16:00:00', N'Đã vệ sinh sạch sẽ'),
  (11, 3, 6, N'Sửa chữa hệ thống điều hòa', 'CLOSED', '2025-01-27 08:00:00', '2025-01-27 15:00:00', N'Đã thay gas điều hòa và kiểm tra compressor'),
  (15, 4, 7, N'Kiểm tra và điều chỉnh hệ thống phanh', 'OPEN', '2025-02-13 09:00:00', NULL, N'Đã đặt lịch bảo trì');

INSERT INTO VehicleConditionReport (ContractID, VehicleID, StaffID, reportTime, battery, damageDescription, photos, ReportType)
VALUES
  (1, 1, 2, '2025-01-15 07:45:00', 90, N'Xe trong tình trạng tốt, không có hư hỏng', '["vcr_51a12345_pre_1.jpg","vcr_51a12345_pre_2.jpg"]', 'PRE_RENTAL'),
  (2, 4, 3, '2025-01-20 08:45:00', 95, N'Xe hoàn hảo, mới bảo dưỡng', '["vcr_51d22222_pre_1.jpg"]', 'PRE_RENTAL'),
  (3, 3, 2, '2025-02-10 06:45:00', 92, N'Xe tốt, pin đầy', '["vcr_51c11111_pre_1.jpg"]', 'PRE_RENTAL'),
  (4, 10, 4, '2025-02-11 09:45:00', 85, N'Xe trong tình trạng tốt', '["vcr_51l88888_pre_1.jpg"]', 'PRE_RENTAL'),
  (5, 11, 6, '2025-01-25 08:15:00', 90, N'Xe hoàn hảo', '["vcr_51m99999_pre_1.jpg"]', 'PRE_RENTAL'),
  (1, 1, 2, '2025-01-17 18:15:00', 35, N'Vết trầy nhỏ ở cửa sau trái, pin còn 35%', '["vcr_51a12345_post_1.jpg","vcr_51a12345_post_2.jpg"]', 'POST_RENTAL'),
  (2, 4, 3, '2025-01-22 17:15:00', 40, N'Xe sạch sẽ, không có hư hỏng mới', '["vcr_51d22222_post_1.jpg"]', 'POST_RENTAL'),
  (5, 11, 6, '2025-01-28 20:15:00', 25, N'Hệ thống điều hòa có vấn đề', '["vcr_51m99999_post_1.jpg"]', 'POST_RENTAL'),
  (10, 13, 7, '2025-01-08 19:15:00', 48, N'Nội thất bẩn, cần vệ sinh', '["vcr_51t14141_post_1.jpg"]', 'POST_RENTAL');

INSERT INTO AuditLog (action, timestamp, UserID)
VALUES
  ('LOGIN', '2025-01-01 08:00:00', 1),
  ('CREATE', '2025-01-02 09:15:00', 2),
  ('UPDATE', '2025-01-03 10:30:00', 3),
  ('DELETE', '2025-01-04 11:45:00', 4),
  ('LOGOUT', '2025-01-05 12:00:00', 1),
  ('VIEW', '2025-01-06 13:20:00', 5),
  ('LOGIN', '2025-01-07 08:05:00', 6),
  ('UPDATE', '2025-01-08 14:00:00', 7),
  ('CREATE', '2025-01-09 15:15:00', 8),
  ('LOGOUT', '2025-01-10 16:30:00', 9);

UPDATE Users
SET EmailVerified = 1;

-- Sample Vehicle Inter-Station Dispatch History (VehicleDispatchLog)
INSERT INTO VehicleDispatchLog (VehicleID, FromStationID, ToStationID, DispatchedByID, Reason, DispatchedAt)
VALUES
  (1,  3, 1, 1, N'Điều chuyển VF 5 Plus về Hải Châu phục vụ khách đặt lịch dài ngày', '2026-12-05 09:15:00'),
  (4,  2, 1, 1, N'Cân bằng dòng xe VF 6 giữa Thanh Khê và Hải Châu dịp cuối tuần', '2026-12-08 16:40:00'),
  (2,  2, 1, 1, N'Cân bằng nhu cầu thuê xe cao điểm cuối tuần tại Chi Nhánh Hải Châu', '2026-12-10 08:30:00'),
  (6,  4, 1, 2, N'Chuyển VF 7 từ Liên Chiểu về Hải Châu sau khi hoàn tất bảo dưỡng 1.000 km', '2026-12-11 11:20:00'),
  (8,  1, 2, 1, N'Bổ sung xe VF 8 cho Chi Nhánh Thanh Khê sau bảo dưỡng định kỳ', '2026-12-12 14:15:00'),
  (10, 1, 2, 1, N'Bổ sung VF 8 cho Chi Nhánh Thanh Khê đáp ứng nhu cầu cao điểm', '2026-12-14 08:00:00'),
  (11, 4, 3, 2, N'Hỗ trợ Chi Nhánh Sơn Trà phục vụ đoàn khách du lịch', '2026-12-15 10:00:00'),
  (13, 3, 4, 1, N'Điều phối VF e34 về Chi Nhánh Liên Chiểu hỗ trợ khu vực sinh viên', '2026-12-16 15:30:00');

-- Sample Traffic Fines (TrafficFine)
INSERT INTO TrafficFine (FineCode, ContractID, VehicleID, CustomerID, StaffID, ViolationTime, ViolationLocation, ViolationType, Authority, FineAmount, DueDate, Notes, Status, CustomerRead, PaidAt, PaymentMethod, CreatedAt)
VALUES
  (N'PN-20261218-TC0101', 1,  1,  8,  2, '2025-01-16 14:30:00', N'Ngã tư Nguyễn Văn Linh - Bạch Đằng, Quận Hải Châu, Đà Nẵng', N'Vượt đèn đỏ tại nút giao', N'Phòng CSGT Công an TP. Đà Nẵng', 4000000, '2026-12-30 17:00:00', N'Hình ảnh trích xuất từ camera phạt nguội nút giao Cầu Rồng. Vui lòng hoàn tất nộp phạt trước hạn.', 'PENDING', 0, NULL, NULL, '2026-12-18 09:00:00'),
  (N'PN-20261218-TC0102', 2,  4,  9,  3, '2025-01-21 15:20:00', N'Đường Võ Nguyên Giáp - Nút giao Phạm Văn Đồng, Sơn Trà, Đà Nẵng', N'Chạy quá tốc độ quy định (68/50 km/h)', N'Phòng CSGT Công an TP. Đà Nẵng', 2500000, '2026-12-28 17:00:00', N'Trích xuất camera bắn tốc độ tuyến ven biển. Đề nghị khách hàng thanh toán trước hạn.', 'PENDING', 0, NULL, NULL, '2026-12-17 10:00:00'),
  (N'PN-20261215-TC0103', 5,  11, 12, 6, '2025-01-26 11:05:00', N'Cầu Sông Hàn - Đường Lê Duẩn, Quận Hải Châu, Đà Nẵng', N'Đỗ xe sai quy định tại khu vực có biển cấm dừng đỗ', N'Phòng CSGT Công an TP. Đà Nẵng', 900000, '2026-12-22 17:00:00', N'Khách hàng đã chủ động chuyển khoản nộp phạt qua VNPay.', 'PAID', 1, '2026-12-16 14:30:00', 'VNPAY', '2026-12-15 09:00:00'),
  (N'PN-20261214-TC0104', 10, 13, 11, 7, '2025-01-07 18:45:00', N'Ngã ba Huế - Điện Biên Phủ, Quận Thanh Khê, Đà Nẵng', N'Đi sai làn đường quy định', N'Phòng CSGT Công an TP. Đà Nẵng', 1500000, '2026-12-20 17:00:00', N'Đã thống nhất khấu trừ trực tiếp từ tiền cọc giữ xe.', 'DEDUCTED', 1, '2026-12-15 16:00:00', 'DEPOSIT_DEDUCTION', '2026-12-14 11:00:00');
