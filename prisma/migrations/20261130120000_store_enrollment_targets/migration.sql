ALTER TABLE storefront_orders ADD COLUMN learning_targets JSONB NOT NULL DEFAULT '{}'::jsonb;
ALTER TABLE storefront_orders ADD CONSTRAINT storefront_learning_targets_object CHECK (jsonb_typeof(learning_targets) = 'object');
