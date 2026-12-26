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

-- Ids come from sequences that hand out 50 at a time. Hibernate switches JDBC batching off for identity columns, so with
-- them every inserted row costs a round trip to a database that is far from the service; with a sequence it takes 50 ids
-- in one round trip and inserts rows in batches. The increment has to equal the allocation size of the entities (the
-- schema validation checks it). The tables are empty in production.
ALTER TABLE expenses.person ALTER COLUMN id DROP IDENTITY;
CREATE SEQUENCE expenses.person_id_seq INCREMENT BY 50 OWNED BY expenses.person.id;
ALTER TABLE expenses.person ALTER COLUMN id SET DEFAULT nextval('expenses.person_id_seq');
ALTER TABLE expenses.expense_group ALTER COLUMN id DROP IDENTITY;
CREATE SEQUENCE expenses.expense_group_id_seq INCREMENT BY 50 OWNED BY expenses.expense_group.id;
ALTER TABLE expenses.expense_group ALTER COLUMN id SET DEFAULT nextval('expenses.expense_group_id_seq');
ALTER TABLE expenses.expense ALTER COLUMN id DROP IDENTITY;
CREATE SEQUENCE expenses.expense_id_seq INCREMENT BY 50 OWNED BY expenses.expense.id;
ALTER TABLE expenses.expense ALTER COLUMN id SET DEFAULT nextval('expenses.expense_id_seq');
ALTER TABLE expenses.settlement ALTER COLUMN id DROP IDENTITY;
CREATE SEQUENCE expenses.settlement_id_seq INCREMENT BY 50 OWNED BY expenses.settlement.id;
ALTER TABLE expenses.settlement ALTER COLUMN id SET DEFAULT nextval('expenses.settlement_id_seq');
