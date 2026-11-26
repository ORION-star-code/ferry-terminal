USE ferry_terminal;

-- 保留已归档班次的座位统计，由各查询按用途筛选归档状态。
CREATE OR REPLACE VIEW v_sailing_inventory AS
SELECT s.id AS sailing_id, s.sailing_no, s.route_id, s.vessel_id, s.departure_at, s.arrival_at, s.fare,
       COUNT(ss.id) AS total_seats,
       COUNT(CASE WHEN ss.status='AVAILABLE' OR (ss.status='HELD' AND ss.expires_at<=CURRENT_TIMESTAMP(6))
                  THEN 1 END) AS available_seats,
       COUNT(CASE WHEN ss.status='HELD' AND ss.expires_at>CURRENT_TIMESTAMP(6) THEN 1 END) AS held_seats,
       COUNT(CASE WHEN ss.status='SOLD' THEN 1 END) AS sold_seats,
       ROUND(100.0 * COUNT(CASE WHEN ss.status='SOLD' THEN 1 END) / NULLIF(COUNT(ss.id),0),2) AS occupancy_pct
FROM sailing s LEFT JOIN sailing_seat ss ON ss.sailing_id=s.id
GROUP BY s.id,s.sailing_no,s.route_id,s.vessel_id,s.departure_at,s.arrival_at,s.fare;
