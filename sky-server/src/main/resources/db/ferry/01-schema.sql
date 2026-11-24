-- 轮渡码头客运管理。目标版本 MySQL 8.0.16+，所有时间均为码头本地时间。
CREATE DATABASE IF NOT EXISTS ferry_terminal CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE ferry_terminal;
SET NAMES utf8mb4;
SET default_storage_engine = InnoDB;

CREATE TABLE IF NOT EXISTS booking_policy (
    id TINYINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    selection_minutes SMALLINT UNSIGNED NOT NULL DEFAULT 5,
    payment_minutes SMALLINT UNSIGNED NOT NULL DEFAULT 5,
    max_tickets TINYINT UNSIGNED NOT NULL DEFAULT 5,
    CHECK (selection_minutes > 0 AND payment_minutes > 0 AND max_tickets BETWEEN 1 AND 5)
);
INSERT INTO booking_policy (id) SELECT 1 WHERE NOT EXISTS (SELECT 1 FROM booking_policy WHERE id = 1);

CREATE TABLE IF NOT EXISTS ferry_user (
    id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    real_name VARCHAR(64) NOT NULL,
    mobile VARCHAR(11) NOT NULL,
    identity_no CHAR(18) NOT NULL,
    role ENUM('ADMIN','CLERK','PASSENGER') NOT NULL DEFAULT 'PASSENGER',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    failed_attempts INT UNSIGNED NOT NULL DEFAULT 0,
    locked_until DATETIME(6),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CHECK (mobile REGEXP '^[0-9]{11}$'),
    CHECK (identity_no REGEXP '^[0-9]{17}[0-9Xx]$'),
    INDEX ix_user_role_name (role,real_name)
);

CREATE TABLE IF NOT EXISTS ferry_route (
    id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    origin_port VARCHAR(100) NOT NULL,
    destination_port VARCHAR(100) NOT NULL,
    duration_minutes INT UNSIGNED NOT NULL,
    description VARCHAR(500),
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE (origin_port,destination_port,name),
    CHECK (origin_port <> destination_port AND duration_minutes > 0)
);

CREATE TABLE IF NOT EXISTS vessel (
    id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL UNIQUE,
    vessel_type ENUM('STANDARD','HIGH_SPEED','LUXURY') NOT NULL,
    capacity SMALLINT UNSIGNED NOT NULL,
    description VARCHAR(500),
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    CHECK (capacity > 0)
);

CREATE TABLE IF NOT EXISTS vessel_seat (
    id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    vessel_id BIGINT UNSIGNED NOT NULL,
    seat_no VARCHAR(12) NOT NULL,
    UNIQUE (vessel_id,seat_no),
    UNIQUE (id,vessel_id),
    FOREIGN KEY (vessel_id) REFERENCES vessel(id)
);

CREATE TABLE IF NOT EXISTS sailing (
    id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    sailing_no VARCHAR(32) NOT NULL UNIQUE,
    route_id BIGINT UNSIGNED NOT NULL,
    vessel_id BIGINT UNSIGNED NOT NULL,
    departure_at DATETIME(6) NOT NULL,
    arrival_at DATETIME(6) NOT NULL,
    fare DECIMAL(10,2) NOT NULL,
    status ENUM('DRAFT','ON_SALE','DEPARTED','COMPLETED','CANCELLED') NOT NULL DEFAULT 'DRAFT',
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE (id,vessel_id),
    INDEX ix_sailing_vessel_time (vessel_id,departure_at,arrival_at),
    INDEX ix_sailing_route_time (route_id,departure_at),
    INDEX ix_sailing_departure (status,departure_at),
    FOREIGN KEY (route_id) REFERENCES ferry_route(id),
    FOREIGN KEY (vessel_id) REFERENCES vessel(id),
    CHECK (departure_at < arrival_at AND fare > 0)
);

CREATE TABLE IF NOT EXISTS booking_order (
    id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    order_no VARCHAR(40) NOT NULL UNIQUE,
    sailing_id BIGINT UNSIGNED NOT NULL,
    buyer_id BIGINT UNSIGNED NOT NULL,
    seller_id BIGINT UNSIGNED,
    status ENUM('PENDING','PAID','CHECKED_IN','COMPLETED','CANCELLED','REFUNDED') NOT NULL DEFAULT 'PENDING',
    total_amount DECIMAL(12,2) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    payment_deadline DATETIME(6) NOT NULL,
    paid_at DATETIME(6),
    UNIQUE (id,sailing_id),
    INDEX ix_order_expiry (status,payment_deadline),
    INDEX ix_order_buyer (buyer_id,created_at),
    INDEX ix_order_seller (seller_id,created_at),
    FOREIGN KEY (sailing_id) REFERENCES sailing(id),
    FOREIGN KEY (buyer_id) REFERENCES ferry_user(id),
    FOREIGN KEY (seller_id) REFERENCES ferry_user(id),
    CHECK (total_amount > 0 AND payment_deadline >= created_at)
);

-- 复合外键保证班次使用本船的座位，且订单只能占用本班座位。
CREATE TABLE IF NOT EXISTS sailing_seat (
    id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    sailing_id BIGINT UNSIGNED NOT NULL,
    vessel_id BIGINT UNSIGNED NOT NULL,
    vessel_seat_id BIGINT UNSIGNED NOT NULL,
    status ENUM('AVAILABLE','HELD','SOLD') NOT NULL DEFAULT 'AVAILABLE',
    held_by BIGINT UNSIGNED,
    expires_at DATETIME(6),
    order_id BIGINT UNSIGNED,
    UNIQUE (sailing_id,vessel_seat_id),
    UNIQUE (id,sailing_id),
    INDEX ix_seat_expiry (status,expires_at),
    FOREIGN KEY (sailing_id,vessel_id) REFERENCES sailing(id,vessel_id),
    FOREIGN KEY (vessel_seat_id,vessel_id) REFERENCES vessel_seat(id,vessel_id),
    FOREIGN KEY (held_by) REFERENCES ferry_user(id),
    FOREIGN KEY (order_id,sailing_id) REFERENCES booking_order(id,sailing_id),
    CHECK ((status='AVAILABLE' AND held_by IS NULL AND expires_at IS NULL AND order_id IS NULL)
        OR (status='HELD' AND held_by IS NOT NULL AND expires_at IS NOT NULL)
        OR (status='SOLD' AND held_by IS NULL AND expires_at IS NULL AND order_id IS NOT NULL))
);

CREATE TABLE IF NOT EXISTS ticket (
    id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    ticket_no VARCHAR(40) NOT NULL UNIQUE,
    order_id BIGINT UNSIGNED NOT NULL,
    sailing_id BIGINT UNSIGNED NOT NULL,
    sailing_seat_id BIGINT UNSIGNED NOT NULL,
    passenger_name VARCHAR(64) NOT NULL,
    identity_no CHAR(18) NOT NULL,
    mobile VARCHAR(11) NOT NULL,
    fare DECIMAL(10,2) NOT NULL,
    status ENUM('PENDING','PAID','CHECKED_IN','COMPLETED','CANCELLED','REFUNDED','EXCHANGED') NOT NULL DEFAULT 'PENDING',
    -- 退票、取消及改签后保留原票；NULL 允许该人或该座再次出票。
    active_flag TINYINT GENERATED ALWAYS AS
        (CASE WHEN status IN ('PENDING','PAID','CHECKED_IN','COMPLETED') THEN 1 ELSE NULL END) STORED,
    UNIQUE (sailing_id,identity_no,active_flag),
    UNIQUE (sailing_seat_id,active_flag),
    FOREIGN KEY (order_id,sailing_id) REFERENCES booking_order(id,sailing_id),
    FOREIGN KEY (sailing_seat_id,sailing_id) REFERENCES sailing_seat(id,sailing_id),
    INDEX ix_ticket_name (passenger_name),
    CHECK (mobile REGEXP '^[0-9]{11}$' AND identity_no REGEXP '^[0-9]{17}[0-9Xx]$' AND fare > 0)
);

CREATE TABLE IF NOT EXISTS ticket_checkin (
    id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    ticket_id BIGINT UNSIGNED NOT NULL UNIQUE,
    inspector_id BIGINT UNSIGNED NOT NULL,
    checked_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id),
    FOREIGN KEY (inspector_id) REFERENCES ferry_user(id)
);

CREATE TABLE IF NOT EXISTS ticket_refund (
    id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    ticket_id BIGINT UNSIGNED NOT NULL UNIQUE,
    operator_id BIGINT UNSIGNED NOT NULL,
    reason VARCHAR(255) NOT NULL,
    refund_amount DECIMAL(10,2) NOT NULL,
    fee DECIMAL(10,2) NOT NULL DEFAULT 0,
    refunded_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX ix_refund_time (refunded_at),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id),
    FOREIGN KEY (operator_id) REFERENCES ferry_user(id),
    CHECK (refund_amount >= 0 AND fee >= 0)
);

CREATE TABLE IF NOT EXISTS ticket_change (
    id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    old_ticket_id BIGINT UNSIGNED NOT NULL UNIQUE,
    new_ticket_id BIGINT UNSIGNED NOT NULL UNIQUE,
    operator_id BIGINT UNSIGNED NOT NULL,
    fare_difference DECIMAL(10,2) NOT NULL,
    changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (old_ticket_id) REFERENCES ticket(id),
    FOREIGN KEY (new_ticket_id) REFERENCES ticket(id),
    FOREIGN KEY (operator_id) REFERENCES ferry_user(id),
    CHECK (old_ticket_id <> new_ticket_id)
);

CREATE TABLE IF NOT EXISTS user_notice (
    id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    order_id BIGINT UNSIGNED NOT NULL,
    message VARCHAR(500) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    read_at DATETIME(6),
    INDEX ix_notice_inbox (user_id,created_at),
    FOREIGN KEY (user_id) REFERENCES ferry_user(id),
    FOREIGN KEY (order_id) REFERENCES booking_order(id)
);

-- 同一班次先聚合库存，避免把座位、退票、检票明细直接连接造成重复计数。
CREATE OR REPLACE VIEW v_sailing_inventory AS
SELECT s.id AS sailing_id, s.sailing_no, s.route_id, s.vessel_id, s.departure_at, s.arrival_at, s.fare,
       COUNT(ss.id) AS total_seats,
       COUNT(CASE WHEN ss.status='AVAILABLE' THEN 1 END) AS available_seats,
       COUNT(CASE WHEN ss.status='HELD' THEN 1 END) AS held_seats,
       COUNT(CASE WHEN ss.status='SOLD' THEN 1 END) AS sold_seats,
       ROUND(100.0 * COUNT(CASE WHEN ss.status='SOLD' THEN 1 END) / NULLIF(COUNT(ss.id),0),2) AS occupancy_pct
FROM sailing s LEFT JOIN sailing_seat ss ON ss.sailing_id=s.id
WHERE s.deleted=FALSE
GROUP BY s.id,s.sailing_no,s.route_id,s.vessel_id,s.departure_at,s.arrival_at,s.fare;

-- 每笔现金变动按实际日期入账；改签用新旧票差价，避免新票全额计入两次。
CREATE OR REPLACE VIEW v_ticket_cashflow AS
SELECT t.id AS ticket_id,o.sailing_id,o.seller_id,o.paid_at AS occurred_at,'SALE' AS event_type,t.fare AS amount
FROM ticket t JOIN booking_order o ON o.id=t.order_id
WHERE o.paid_at IS NOT NULL AND NOT EXISTS (SELECT 1 FROM ticket_change c WHERE c.new_ticket_id=t.id)
UNION ALL
SELECT t.id,t.sailing_id,o.seller_id,r.refunded_at,'REFUND',-r.refund_amount
FROM ticket_refund r JOIN ticket t ON t.id=r.ticket_id JOIN booking_order o ON o.id=t.order_id
UNION ALL
SELECT t.id,t.sailing_id,o.seller_id,c.changed_at,'CHANGE',c.fare_difference
FROM ticket_change c JOIN ticket t ON t.id=c.new_ticket_id JOIN booking_order o ON o.id=t.order_id;
