\getenv replication_password REPLICATION_PASSWORD
CREATE ROLE replicator WITH REPLICATION LOGIN PASSWORD :'replication_password';
COPY (SELECT 'host replication replicator all scram-sha-256') TO PROGRAM 'cat >> "$PGDATA/pg_hba.conf"';
