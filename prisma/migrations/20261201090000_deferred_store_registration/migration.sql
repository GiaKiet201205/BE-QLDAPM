-- Deferred applications remain pending for Admin review without holding a seat.
-- Payment is enabled after confirmation; existing orders retain their previous rules.
ALTER TABLE storefront_orders
  ADD COLUMN payment_deferred BOOLEAN NOT NULL DEFAULT false;
CREATE INDEX storefront_deferred_pending_idx
  ON storefront_orders(created_at)
  WHERE status='PENDING' AND payment_deferred;
