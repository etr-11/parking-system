#!/bin/sh
set -eu
psql --username "$POSTGRES_USER" --dbname postgres --set ON_ERROR_STOP=1 \
    --set parking_password="$PARKING_DB_PASSWORD" --set booking_password="$BOOKING_DB_PASSWORD" <<'SQL'
CREATE ROLE parking_app LOGIN PASSWORD :'parking_password';
CREATE ROLE booking_app LOGIN PASSWORD :'booking_password';
CREATE DATABASE parking_db OWNER parking_app;
CREATE DATABASE booking_db OWNER booking_app;
REVOKE ALL ON DATABASE parking_db FROM PUBLIC;
REVOKE ALL ON DATABASE booking_db FROM PUBLIC;
SQL

