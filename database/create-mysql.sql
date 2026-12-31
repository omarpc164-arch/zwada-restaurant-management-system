-- Run once from an authorized MySQL administration session.
-- This intentionally fails if the selected database already exists.
CREATE DATABASE zwada_v2 CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
-- Give a dedicated account access to this database only.
-- Start the application to install the tables into the empty schema.
