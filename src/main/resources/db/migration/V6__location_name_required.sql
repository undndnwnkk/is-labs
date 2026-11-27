UPDATE locations SET name = 'Локация #' || id WHERE name IS NULL OR btrim(name) = '';

ALTER TABLE locations ALTER COLUMN name SET NOT NULL;
ALTER TABLE locations ADD CONSTRAINT location_name_not_blank CHECK (btrim(name) <> '');
