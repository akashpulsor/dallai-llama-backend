CREATE USER pre_production_user WITH PASSWORD 'e2e';
CREATE DATABASE pre_production_db OWNER pre_production_user;
CREATE USER post_production_user WITH PASSWORD 'e2e';
CREATE DATABASE post_production_db OWNER post_production_user;
\c pre_production_db
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pgcrypto;
\c post_production_db
CREATE EXTENSION IF NOT EXISTS pgcrypto;
