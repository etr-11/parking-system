CREATE EXTENSION IF NOT EXISTS btree_gist;
CREATE TABLE bookings (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL,
    space_id uuid NOT NULL,
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    status varchar(20) NOT NULL CHECK (status IN ('RESERVED','CHECKED_IN','COMPLETED','CANCELLED')),
    tariff numeric(12,2) NOT NULL CHECK (tariff > 0),
    estimated_cost numeric(24,2) NOT NULL,
    final_cost numeric(24,2),
    checked_in_at timestamptz,
    checked_out_at timestamptz,
    CHECK (starts_at < ends_at),
    CONSTRAINT bookings_no_overlap EXCLUDE USING gist
        (space_id WITH =, tstzrange(starts_at, ends_at, '[)') WITH &&)
        WHERE (status IN ('RESERVED','CHECKED_IN'))
);
CREATE UNIQUE INDEX bookings_one_checked_in ON bookings(space_id) WHERE status = 'CHECKED_IN';
CREATE INDEX bookings_owner ON bookings(owner_id, starts_at DESC);
