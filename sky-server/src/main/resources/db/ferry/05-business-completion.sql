USE ferry_terminal;
SET NAMES utf8mb4;

SET @extend_order_status = IF(
    EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema=DATABASE() AND table_name='booking_order' AND column_name='status'
            AND LOCATE('INCOMPLETE_TRAVEL',column_type)>0),
    'SELECT 1',
    'ALTER TABLE booking_order MODIFY status ENUM(''PENDING'',''PAID'',''CHECKED_IN'',''COMPLETED'',''CANCELLED'',''REFUNDED'',''EXCHANGED'',''INCOMPLETE_TRAVEL'') NOT NULL DEFAULT ''PENDING'''
);
PREPARE order_status_migration FROM @extend_order_status;
EXECUTE order_status_migration;
DEALLOCATE PREPARE order_status_migration;

SET @add_refund_type = IF(
    EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema=DATABASE() AND table_name='ticket_refund' AND column_name='refund_type'),
    'SELECT 1',
    'ALTER TABLE ticket_refund ADD COLUMN refund_type ENUM(''VOLUNTARY'',''SAILING_CANCELLED'') NOT NULL DEFAULT ''VOLUNTARY'''
);
PREPARE refund_type_migration FROM @add_refund_type;
EXECUTE refund_type_migration;
DEALLOCATE PREPARE refund_type_migration;

START TRANSACTION;

-- 以逐票检票记录为准，修复已到港订单的历史状态。
UPDATE booking_order o
JOIN sailing s ON s.id=o.sailing_id
SET o.status=CASE WHEN EXISTS (
    SELECT 1 FROM ticket t
    LEFT JOIN ticket_checkin c ON c.ticket_id=t.id
    WHERE t.order_id=o.id AND c.id IS NULL
) THEN 'INCOMPLETE_TRAVEL' ELSE 'COMPLETED' END
WHERE s.status='COMPLETED' AND o.status IN ('PAID','CHECKED_IN','COMPLETED') AND o.paid_at IS NOT NULL
    AND EXISTS (SELECT 1 FROM ticket t WHERE t.order_id=o.id);

-- 原退款备注可人工填写，用同笔系统通知确认历史自动退款。
UPDATE ticket_refund r
JOIN ticket t ON t.id=r.ticket_id
JOIN sailing s ON s.id=t.sailing_id
SET r.refund_type='SAILING_CANCELLED'
WHERE r.refund_type='VOLUNTARY' AND s.status='CANCELLED' AND r.fee=0 AND r.refund_amount=t.fare
    AND r.reason='班次取消，全额退款'
    AND EXISTS (
        SELECT 1 FROM user_notice n
        WHERE n.order_id=t.order_id AND n.created_at=r.refunded_at
            AND n.message=CONCAT('班次 ',s.sailing_no,' 已取消，订单已全额退款')
    );

COMMIT;
