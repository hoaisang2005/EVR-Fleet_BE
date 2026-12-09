-- Fix existing data in database to match Java enum names
-- Run this SQL script directly in your SQL Server database

-- Fix UserRole values
UPDATE Users SET Role = 'CUSTOMER' WHERE Role = 'Customer';
UPDATE Users SET Role = 'STAFF' WHERE Role = 'Staff';
UPDATE Users SET Role = 'ADMIN' WHERE Role = 'Admin';

-- Fix UserStatus values
UPDATE Users SET Status = 'PENDING_VERIFICATION' WHERE Status = 'Pending Verification';
UPDATE Users SET Status = 'ACTIVE' WHERE Status = 'Active';
UPDATE Users SET Status = 'SUSPENDED' WHERE Status = 'Suspended';
UPDATE Users SET Status = 'DELETED' WHERE Status = 'Deleted';
UPDATE Users SET EmailVerified = 1 WHERE Status = 'ACTIVE' AND (EmailVerified IS NULL OR EmailVerified = 0);

-- Fix Contract Status values (Direct Vehicle Rental Contracts)
UPDATE Contract SET Status = 'PENDING' WHERE Status = 'Pending';
UPDATE Contract SET Status = 'ACTIVE' WHERE Status = 'Active';
UPDATE Contract SET Status = 'COMPLETED' WHERE Status = 'Completed';
UPDATE Contract SET Status = 'CANCELLED' WHERE Status = 'Cancelled';
UPDATE Contract SET Status = 'DENIED' WHERE Status = 'Denied';
UPDATE Contract SET Status = 'VIOLATED' WHERE Status = 'Violated';

-- Fix BookingStatus values (Charging Station Bookings)
UPDATE Booking SET BookingStatus = 'PENDING' WHERE BookingStatus = 'Pending';
UPDATE Booking SET BookingStatus = 'CONFIRMED' WHERE BookingStatus = 'Confirmed';
UPDATE Booking SET BookingStatus = 'CHARGING' WHERE BookingStatus = 'Charging';
UPDATE Booking SET BookingStatus = 'COMPLETED' WHERE BookingStatus = 'Completed';
UPDATE Booking SET BookingStatus = 'CANCELLED' WHERE BookingStatus = 'Cancelled';
UPDATE Booking SET BookingStatus = 'NO_SHOW' WHERE BookingStatus = 'No_Show' OR BookingStatus = 'NoShow';
UPDATE Booking SET BookingStatus = 'DENIED' WHERE BookingStatus = 'Denied';

-- Fix VehicleStatus values
UPDATE Vehicle SET status = 'AVAILABLE' WHERE status = 'Available';
UPDATE Vehicle SET status = 'RENTED' WHERE status = 'Rented';
UPDATE Vehicle SET status = 'MAINTENANCE' WHERE status = 'Maintenance';

-- Fix ChargingPortStatus values
UPDATE ChargingPort SET Status = 'AVAILABLE' WHERE Status = 'Available';
UPDATE ChargingPort SET Status = 'RESERVED' WHERE Status = 'Reserved';
UPDATE ChargingPort SET Status = 'OCCUPIED' WHERE Status = 'Occupied';
UPDATE ChargingPort SET Status = 'MAINTENANCE' WHERE Status = 'Maintenance';
UPDATE ChargingPort SET Status = 'OFFLINE' WHERE Status = 'Offline';

-- Fix PaymentType values (Unified Payment table: RENTAL_CONTRACT | CHARGING_BOOKING | DEPOSIT)
UPDATE Payment SET PaymentType = 'RENTAL_CONTRACT' WHERE PaymentType IS NULL AND ContractID IS NOT NULL;
UPDATE Payment SET PaymentType = 'CHARGING_BOOKING' WHERE PaymentType IS NULL AND BookingID IS NOT NULL;
UPDATE Payment SET PaymentType = 'DEPOSIT' WHERE UPPER(PaymentType) = 'DEPOSIT';

-- Fix FeedbackType values (Unified Feedback table: REVIEW | COMPLAINT)
UPDATE Feedback SET FeedbackType = 'REVIEW' WHERE FeedbackType IS NULL AND Stars IS NOT NULL;
UPDATE Feedback SET FeedbackType = 'COMPLAINT' WHERE FeedbackType IS NULL AND Stars IS NULL;

-- Fix IssueReport issueCategory values (match IssueCategory Java enum names)
UPDATE IssueReport SET issueCategory = 'MECHANICAL' WHERE LOWER(issueCategory) = 'mechanical';
UPDATE IssueReport SET issueCategory = 'ELECTRICAL' WHERE LOWER(issueCategory) = 'electrical';
UPDATE IssueReport SET issueCategory = 'COSMETIC' WHERE LOWER(issueCategory) = 'cosmetic';
UPDATE IssueReport SET issueCategory = 'SAFETY' WHERE LOWER(issueCategory) = 'safety';
