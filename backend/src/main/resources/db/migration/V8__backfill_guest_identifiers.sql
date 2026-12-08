-- Assign permanent identifiers to existing guest patients without changing UUIDs or relationships.
WITH ranked_missing AS (
    SELECT
        p.id,
        ROW_NUMBER() OVER (ORDER BY p.created_at, p.id) AS position
    FROM patients p
    WHERE p.visitor_type = 'GUEST'
      AND (p.identifier IS NULL OR BTRIM(p.identifier) = '')
),
existing_max AS (
    SELECT COALESCE(MAX(CAST(SUBSTRING(identifier FROM '^GST-([0-9]+)$') AS INTEGER)), 0) AS max_number
    FROM patients
    WHERE visitor_type = 'GUEST'
      AND identifier ~ '^GST-[0-9]+$'
)
UPDATE patients p
SET identifier = 'GST-' || LPAD((existing_max.max_number + ranked_missing.position)::TEXT, 6, '0')
FROM ranked_missing
CROSS JOIN existing_max
WHERE p.id = ranked_missing.id;
