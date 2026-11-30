ALTER TABLE storefront_orders
 ADD COLUMN reservation_expires_at TIMESTAMPTZ(6) NOT NULL DEFAULT (CURRENT_TIMESTAMP + interval '24 hours'),
 ADD COLUMN payment_due_date DATE,
 ADD COLUMN confirmation_note VARCHAR(500),
 ADD COLUMN confirmed_by VARCHAR(50),
 ADD COLUMN confirmed_at TIMESTAMPTZ(6),
 ADD COLUMN payment_method VARCHAR(20),
 ADD COLUMN receipt_reference VARCHAR(100),
 ADD COLUMN received_by VARCHAR(50);
CREATE UNIQUE INDEX storefront_manual_receipt_unique ON storefront_orders(payment_method,receipt_reference) WHERE receipt_reference IS NOT NULL;
CREATE INDEX storefront_expiry_idx ON storefront_orders(reservation_expires_at) WHERE status='PENDING' AND payment_status<>'PAID';
UPDATE storefront_orders o SET learning_targets=COALESCE((
 SELECT jsonb_object_agg(course_id,targets) FROM (
  SELECT i.course_id,jsonb_object_agg(t.target_type,t.required_target) AS targets
  FROM storefront_order_items i JOIN class_target_requirements t ON t.class_id=i.class_id
  WHERE i.order_id=o.order_id GROUP BY i.course_id
 ) x
),'{}'::jsonb) WHERE o.status='PENDING';
