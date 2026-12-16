CREATE TABLE accounts (
    id uuid PRIMARY KEY,
    email varchar(254) NOT NULL UNIQUE,
    password_hash varchar(100) NOT NULL,
    role varchar(10) NOT NULL CHECK (role IN ('USER','ADMIN'))
);
CREATE TABLE parkings (
    id uuid PRIMARY KEY,
    name varchar(120) NOT NULL,
    address varchar(240) NOT NULL,
    tariff numeric(12,2) NOT NULL CHECK (tariff > 0)
);
CREATE TABLE spaces (
    id uuid PRIMARY KEY,
    parking_id uuid NOT NULL REFERENCES parkings(id),
    label varchar(40) NOT NULL,
    zone varchar(40) NOT NULL,
    type varchar(30) NOT NULL,
    enabled boolean NOT NULL,
    UNIQUE (parking_id, label)
);
