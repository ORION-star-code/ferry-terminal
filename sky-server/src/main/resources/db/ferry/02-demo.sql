-- 仅首次导入示例航次。示例账号禁用，随机口令不可用于登录。
USE ferry_terminal;
SET NAMES utf8mb4;
START TRANSACTION;
SELECT id INTO @policy FROM booking_policy WHERE id=1 FOR UPDATE;
SET @seed_needed = NOT EXISTS (SELECT 1 FROM sailing WHERE sailing_no='DEMO-FERRY-001');
SET @demo_time = CURRENT_TIMESTAMP(6);

INSERT INTO ferry_user (username,password_hash,real_name,mobile,identity_no,role,enabled)
SELECT username, SHA2(RANDOM_BYTES(32),256), real_name, mobile, identity_no, role, FALSE
FROM (
    SELECT 'demo_admin' AS username,'演示管理员' AS real_name,'13000000001' AS mobile,'000000200001010011' AS identity_no,'ADMIN' AS role
    UNION ALL SELECT 'demo_clerk','演示售票员','13000000002','000000200001010022','CLERK'
    UNION ALL SELECT 'demo_passenger','演示乘客','13000000003','000000200001010033','PASSENGER'
) accounts WHERE @seed_needed;

INSERT INTO ferry_route (name,origin_port,destination_port,duration_minutes)
SELECT '示例海岛线','海湾港','海岛港',60 WHERE @seed_needed;
INSERT INTO vessel (name,vessel_type,capacity)
SELECT '示例海鸥号','HIGH_SPEED',4 WHERE @seed_needed;
SELECT id INTO @vessel FROM vessel WHERE name='示例海鸥号';
SELECT id INTO @route FROM ferry_route WHERE name='示例海岛线' AND origin_port='海湾港' AND destination_port='海岛港';
INSERT INTO vessel_seat (vessel_id,seat_no)
SELECT @vessel,seat_no FROM (SELECT '1A' AS seat_no UNION ALL SELECT '1B' UNION ALL SELECT '2A' UNION ALL SELECT '2B') seats WHERE @seed_needed;

INSERT INTO sailing (sailing_no,route_id,vessel_id,departure_at,arrival_at,fare,status)
SELECT sailing_no,@route,@vessel,departure_at,DATE_ADD(departure_at,INTERVAL 60 MINUTE),80.00,'ON_SALE'
FROM (SELECT 'DEMO-FERRY-001' AS sailing_no, DATE_ADD(@demo_time,INTERVAL 3 HOUR) AS departure_at
      UNION ALL SELECT 'DEMO-FERRY-002',DATE_ADD(@demo_time,INTERVAL 1 DAY)) timeslots WHERE @seed_needed;
INSERT INTO sailing_seat (sailing_id,vessel_id,vessel_seat_id)
SELECT s.id,s.vessel_id,vs.id FROM sailing s JOIN vessel_seat vs ON vs.vessel_id=s.vessel_id
WHERE s.sailing_no IN ('DEMO-FERRY-001','DEMO-FERRY-002') AND @seed_needed;

SELECT id INTO @sailing FROM sailing WHERE sailing_no='DEMO-FERRY-001';
SELECT id INTO @buyer FROM ferry_user WHERE username='demo_passenger';
SELECT id INTO @clerk FROM ferry_user WHERE username='demo_clerk';
INSERT INTO booking_order (order_no,sailing_id,buyer_id,seller_id,status,total_amount,created_at,payment_deadline,paid_at)
SELECT order_no,@sailing,@buyer,@clerk,status,total,@demo_time,DATE_ADD(@demo_time,INTERVAL 5 MINUTE),@demo_time
FROM (SELECT 'DEMO-ORDER-001' AS order_no,'PAID' AS status,160 AS total
      UNION ALL SELECT 'DEMO-ORDER-002','REFUNDED',80) orders_to_seed WHERE @seed_needed;
INSERT INTO ticket (ticket_no,order_id,sailing_id,sailing_seat_id,passenger_name,identity_no,mobile,fare,status)
SELECT d.ticket_no,o.id,@sailing,ss.id,d.passenger,d.identity_no,d.mobile,80,d.status
FROM (SELECT 'DEMO-TICKET-001' AS ticket_no,'DEMO-ORDER-001' AS order_no,'1A' AS seat_no,'演示乘客' AS passenger,'000000200001010033' AS identity_no,'13000000003' AS mobile,'CHECKED_IN' AS status
      UNION ALL SELECT 'DEMO-TICKET-002','DEMO-ORDER-001','1B','演示同行人','000000200001010044','13000000004','PAID'
      UNION ALL SELECT 'DEMO-TICKET-003','DEMO-ORDER-002','2A','演示退票人','000000200001010055','13000000005','REFUNDED') d
JOIN booking_order o ON o.order_no=d.order_no
JOIN vessel_seat vs ON vs.vessel_id=@vessel AND vs.seat_no=d.seat_no
JOIN sailing_seat ss ON ss.sailing_id=@sailing AND ss.vessel_seat_id=vs.id
WHERE @seed_needed;
UPDATE sailing_seat ss JOIN ticket t ON t.sailing_seat_id=ss.id
SET ss.status='SOLD',ss.order_id=t.order_id
WHERE t.ticket_no IN ('DEMO-TICKET-001','DEMO-TICKET-002') AND @seed_needed;
INSERT INTO ticket_checkin (ticket_id,inspector_id,checked_at)
SELECT id,@clerk,@demo_time FROM ticket WHERE ticket_no='DEMO-TICKET-001' AND @seed_needed;
INSERT INTO ticket_refund (ticket_id,operator_id,reason,refund_amount,fee,refunded_at)
SELECT id,@clerk,'演示：乘客行程调整',80,0,@demo_time FROM ticket WHERE ticket_no='DEMO-TICKET-003' AND @seed_needed;
COMMIT;
