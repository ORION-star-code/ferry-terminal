USE ferry_terminal;

UPDATE booking_policy SET selection_minutes=3, payment_minutes=15, max_tickets=5 WHERE id=1;

ALTER TABLE booking_order
    MODIFY buyer_id BIGINT UNSIGNED NULL,
    MODIFY status ENUM('PENDING','PAID','CHECKED_IN','COMPLETED','CANCELLED','REFUNDED','EXCHANGED') NOT NULL DEFAULT 'PENDING';
ALTER TABLE ticket MODIFY mobile VARCHAR(11) NULL;

SET @seat_migration=IF(EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema=DATABASE() AND table_name='vessel_seat' AND column_name='enabled'
), 'SELECT 1', 'ALTER TABLE vessel_seat ADD COLUMN enabled BOOLEAN NOT NULL DEFAULT TRUE');
PREPARE seat_migration FROM @seat_migration;
EXECUTE seat_migration;
DEALLOCATE PREPARE seat_migration;

-- 查询时立即显示到期座位。定时任务仍负责回写订单和库存状态。
CREATE OR REPLACE VIEW v_sailing_inventory AS
SELECT s.id AS sailing_id, s.sailing_no, s.route_id, s.vessel_id, s.departure_at, s.arrival_at, s.fare,
       COUNT(ss.id) AS total_seats,
       COUNT(CASE WHEN ss.status='AVAILABLE' OR (ss.status='HELD' AND ss.expires_at<=CURRENT_TIMESTAMP(6))
                  THEN 1 END) AS available_seats,
       COUNT(CASE WHEN ss.status='HELD' AND ss.expires_at>CURRENT_TIMESTAMP(6) THEN 1 END) AS held_seats,
       COUNT(CASE WHEN ss.status='SOLD' THEN 1 END) AS sold_seats,
       ROUND(100.0 * COUNT(CASE WHEN ss.status='SOLD' THEN 1 END) / NULLIF(COUNT(ss.id),0),2) AS occupancy_pct
FROM sailing s LEFT JOIN sailing_seat ss ON ss.sailing_id=s.id
WHERE s.deleted=FALSE
GROUP BY s.id,s.sailing_no,s.route_id,s.vessel_id,s.departure_at,s.arrival_at,s.fare;
