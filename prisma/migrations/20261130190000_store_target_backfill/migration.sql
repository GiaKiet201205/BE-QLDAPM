-- Structured requirements for the legacy storefront classes with documented numeric goals.
INSERT INTO class_target_requirements(class_target_requirement_id,class_id,target_type,required_target)
SELECT 'store-legacy-'||class_id,class_id,'LR_TOTAL',650 FROM classes WHERE class_id IN ('GK-TOEIC-1226-A','GK-TOEIC-1226-B','GK-TOEIC-1226-C') AND course_id='toeic-650'
ON CONFLICT(class_id,target_type) DO NOTHING;
INSERT INTO class_target_requirements(class_target_requirement_id,class_id,target_type,required_target)
SELECT 'store-legacy-'||class_id,class_id,'OVERALL_BAND',4.5 FROM classes WHERE class_id='GK-IELTS-1226' AND course_id='ielts-starter'
ON CONFLICT(class_id,target_type) DO NOTHING;
UPDATE storefront_orders o SET learning_targets=COALESCE((
 SELECT jsonb_object_agg(course_id,targets) FROM (
 SELECT i.course_id,jsonb_object_agg(t.target_type,t.required_target) AS targets
 FROM storefront_order_items i JOIN class_target_requirements t ON t.class_id=i.class_id
 WHERE i.order_id=o.order_id GROUP BY i.course_id
 ) x
),'{}'::jsonb) WHERE o.status='PENDING' AND o.payment_status<>'PAID';
