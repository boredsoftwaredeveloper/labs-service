-- Hisab Barabar: an expense's split keeps the value that was sent and its place in the list that was sent.
-- The API returns the value (an amount, basis points or a share count; null for an equal split) so that an edit reopens
-- the expense as it was entered, and the place decides the rounding (equal remainders keep the order of the list), so
-- the participants have to come back in the order they were given. Both columns are nullable or defaulted and the
-- expense tables are empty in production, so the change is instant.

ALTER TABLE expenses.expense_split
    ADD COLUMN split_value BIGINT,
    ADD COLUMN position SMALLINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_split_value CHECK (split_value IS NULL OR split_value BETWEEN 0 AND 100000000000),
    ADD CONSTRAINT ck_split_position CHECK (position BETWEEN 0 AND 29);
