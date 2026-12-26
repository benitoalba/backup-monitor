-- The user of the integration tests, in the temporary Oracle database of the pipeline. In
-- Oracle, tables live in a tablespace, and a user needs a quota to write in it.
WHENEVER SQLERROR EXIT FAILURE
ALTER SESSION SET CONTAINER = FREEPDB1;
CREATE TABLESPACE backups
    DATAFILE '/opt/oracle/oradata/FREE/FREEPDB1/backups01.dbf' SIZE 20M AUTOEXTEND ON;
CREATE USER backups IDENTIFIED BY "test" DEFAULT TABLESPACE backups QUOTA UNLIMITED ON backups;
-- CREATE SEQUENCE is for the IDENTITY column: Oracle numbers the rows with a hidden sequence.
GRANT CREATE SESSION, CREATE TABLE, CREATE SEQUENCE TO backups;
EXIT
