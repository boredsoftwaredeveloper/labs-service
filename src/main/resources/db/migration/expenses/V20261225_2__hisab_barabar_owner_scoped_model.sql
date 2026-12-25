-- Hisab Barabar: the owner-scoped model replaces the old global-user model (docs/adr/0001-hisab-barabar-architecture.md).
-- Every row belongs to one account (owner_sub, the token's sub). Children point at their parents through composite foreign
-- keys that include owner_sub, so a row can never reference another owner's row, whatever the application does.
-- Row level security is on with no policies: the role that owns the tables is unaffected, any other role gets nothing.
-- The foreign keys that point at person and group_member are DEFERRABLE INITIALLY DEFERRED: deleting a group or an owner
-- cascades to those tables and to the rows that reference them in no fixed order, and an immediate check would fail in the
-- middle of the cascade. They are still enforced, at commit.

-- The old tables held no data in production. Every old table references app_user, so an empty app_user means all are empty.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM expenses.app_user) THEN
        RAISE EXCEPTION 'expenses.app_user is not empty: export its data before replacing the model';
    END IF;
END $$;

DROP TABLE expenses.settlement;
DROP TABLE expenses.expense_split;
DROP TABLE expenses.expense;
DROP TABLE expenses.group_member;
DROP TABLE expenses.expense_group;
DROP TABLE expenses.app_user;

-- One row per account that has used the app. It is the parent of everything the account owns (deleting it deletes all of
-- it) and the row that writes lock, so two requests of one account cannot both pass a count limit.
CREATE TABLE expenses.ledger_owner (
    owner_sub        UUID PRIMARY KEY,
    default_currency VARCHAR(3),
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT ck_ledger_owner_currency CHECK (default_currency IS NULL OR default_currency ~ '^[A-Z]{3}$')
);

-- The owner's own address book. Public ids are random UUIDs; the bigint id never leaves the service.
CREATE TABLE expenses.person (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id  UUID NOT NULL DEFAULT gen_random_uuid(),
    owner_sub  UUID NOT NULL REFERENCES expenses.ledger_owner (owner_sub) ON DELETE CASCADE,
    name       VARCHAR(60) NOT NULL,
    email      VARCHAR(254),
    is_self    BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT ux_person_public UNIQUE (public_id),
    CONSTRAINT ux_person_owner_id UNIQUE (owner_sub, id),
    CONSTRAINT ck_person_name CHECK (btrim(name) <> '')
);
CREATE UNIQUE INDEX ux_person_one_self ON expenses.person (owner_sub) WHERE is_self;

CREATE TABLE expenses.expense_group (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id  UUID NOT NULL DEFAULT gen_random_uuid(),
    owner_sub  UUID NOT NULL REFERENCES expenses.ledger_owner (owner_sub) ON DELETE CASCADE,
    name       VARCHAR(60) NOT NULL,
    currency   VARCHAR(3) NOT NULL,
    version    BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT ux_group_public UNIQUE (public_id),
    CONSTRAINT ux_group_owner_id UNIQUE (owner_sub, id),
    CONSTRAINT ck_group_name CHECK (btrim(name) <> ''),
    CONSTRAINT ck_group_currency CHECK (currency ~ '^[A-Z]{3}$')
);

CREATE TABLE expenses.group_member (
    owner_sub UUID NOT NULL,
    group_id  BIGINT NOT NULL,
    person_id BIGINT NOT NULL,
    PRIMARY KEY (group_id, person_id),
    CONSTRAINT ux_member_owner UNIQUE (owner_sub, group_id, person_id),
    CONSTRAINT fk_member_group FOREIGN KEY (owner_sub, group_id) REFERENCES expenses.expense_group (owner_sub, id) ON DELETE CASCADE,
    CONSTRAINT fk_member_person FOREIGN KEY (owner_sub, person_id) REFERENCES expenses.person (owner_sub, id) DEFERRABLE INITIALLY DEFERRED
);
CREATE INDEX ix_member_person ON expenses.group_member (owner_sub, person_id);

CREATE TABLE expenses.expense (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id    UUID NOT NULL DEFAULT gen_random_uuid(),
    owner_sub    UUID NOT NULL,
    group_id     BIGINT NOT NULL,
    description  VARCHAR(100) NOT NULL,
    amount_minor BIGINT NOT NULL,
    paid_by      BIGINT NOT NULL,
    split_type   VARCHAR(10) NOT NULL,
    expense_date DATE NOT NULL,
    version      BIGINT NOT NULL DEFAULT 0,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT ux_expense_public UNIQUE (public_id),
    CONSTRAINT ux_expense_owner_group_id UNIQUE (owner_sub, group_id, id),
    CONSTRAINT ck_expense_amount CHECK (amount_minor BETWEEN 1 AND 100000000000),
    CONSTRAINT ck_expense_split_type CHECK (split_type IN ('EQUAL', 'EXACT', 'PERCENT', 'SHARES')),
    CONSTRAINT ck_expense_description CHECK (btrim(description) <> ''),
    CONSTRAINT fk_expense_group FOREIGN KEY (owner_sub, group_id) REFERENCES expenses.expense_group (owner_sub, id) ON DELETE CASCADE,
    CONSTRAINT fk_expense_payer FOREIGN KEY (owner_sub, group_id, paid_by) REFERENCES expenses.group_member (owner_sub, group_id, person_id) DEFERRABLE INITIALLY DEFERRED
);
CREATE INDEX ix_expense_group_date ON expenses.expense (owner_sub, group_id, expense_date DESC, id DESC);

-- One row per person sharing an expense: what that person owes the payer (the payer's own share included).
CREATE TABLE expenses.expense_split (
    owner_sub  UUID NOT NULL,
    group_id   BIGINT NOT NULL,
    expense_id BIGINT NOT NULL,
    person_id  BIGINT NOT NULL,
    owed_minor BIGINT NOT NULL,
    PRIMARY KEY (expense_id, person_id),
    CONSTRAINT ck_split_owed CHECK (owed_minor BETWEEN 0 AND 100000000000),
    CONSTRAINT fk_split_expense FOREIGN KEY (owner_sub, group_id, expense_id) REFERENCES expenses.expense (owner_sub, group_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_split_member FOREIGN KEY (owner_sub, group_id, person_id) REFERENCES expenses.group_member (owner_sub, group_id, person_id) DEFERRABLE INITIALLY DEFERRED
);
CREATE INDEX ix_split_owner_group ON expenses.expense_split (owner_sub, group_id, person_id);

-- A payment that already happened between two members of a group.
CREATE TABLE expenses.settlement (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id    UUID NOT NULL DEFAULT gen_random_uuid(),
    owner_sub    UUID NOT NULL,
    group_id     BIGINT NOT NULL,
    from_person  BIGINT NOT NULL,
    to_person    BIGINT NOT NULL,
    amount_minor BIGINT NOT NULL,
    settled_on   DATE NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT ux_settlement_public UNIQUE (public_id),
    CONSTRAINT ck_settlement_amount CHECK (amount_minor BETWEEN 1 AND 100000000000),
    CONSTRAINT ck_settlement_distinct CHECK (from_person <> to_person),
    CONSTRAINT fk_settlement_group FOREIGN KEY (owner_sub, group_id) REFERENCES expenses.expense_group (owner_sub, id) ON DELETE CASCADE,
    CONSTRAINT fk_settlement_from FOREIGN KEY (owner_sub, group_id, from_person) REFERENCES expenses.group_member (owner_sub, group_id, person_id) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT fk_settlement_to FOREIGN KEY (owner_sub, group_id, to_person) REFERENCES expenses.group_member (owner_sub, group_id, person_id) DEFERRABLE INITIALLY DEFERRED
);
CREATE INDEX ix_settlement_group ON expenses.settlement (owner_sub, group_id, settled_on DESC, id DESC);

-- Net balance per member and group, in minor units: positive means the person is owed, negative means the person owes.
-- Paying an expense adds its amount; each split subtracts what the person owes; sending a payment adds, receiving subtracts.
-- The one definition used by every balance the API returns. Members with no activity have no row (callers left join).
-- security_invoker: the view runs with the caller's rights, so it never grants more than the tables do.
CREATE VIEW expenses.member_net WITH (security_invoker = true) AS
SELECT owner_sub, group_id, person_id, SUM(delta)::BIGINT AS net_minor
FROM (
    SELECT owner_sub, group_id, paid_by AS person_id, amount_minor AS delta FROM expenses.expense
    UNION ALL
    SELECT owner_sub, group_id, person_id, -owed_minor FROM expenses.expense_split
    UNION ALL
    SELECT owner_sub, group_id, from_person, amount_minor FROM expenses.settlement
    UNION ALL
    SELECT owner_sub, group_id, to_person, -amount_minor FROM expenses.settlement
) legs
GROUP BY owner_sub, group_id, person_id;

ALTER TABLE expenses.ledger_owner ENABLE ROW LEVEL SECURITY;
ALTER TABLE expenses.person ENABLE ROW LEVEL SECURITY;
ALTER TABLE expenses.expense_group ENABLE ROW LEVEL SECURITY;
ALTER TABLE expenses.group_member ENABLE ROW LEVEL SECURITY;
ALTER TABLE expenses.expense ENABLE ROW LEVEL SECURITY;
ALTER TABLE expenses.expense_split ENABLE ROW LEVEL SECURITY;
ALTER TABLE expenses.settlement ENABLE ROW LEVEL SECURITY;
