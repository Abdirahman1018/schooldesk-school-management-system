#!/bin/sh
set -eu
. /usr/local/lib/schooldesk-db-client.sh

schooldesk_make_defaults /run/secrets/mysql_root_password root
trap schooldesk_remove_defaults EXIT
schooldesk_check_secret /run/secrets/schooldesk_migration_db_password
schooldesk_check_secret /run/secrets/schooldesk_app_db_password
migration_password="$(cat /run/secrets/schooldesk_migration_db_password)"
app_password="$(cat /run/secrets/schooldesk_app_db_password)"

mysql --defaults-extra-file="$SCHOOLDESK_DEFAULTS_FILE" --protocol=socket <<SQL
CREATE USER 'schooldesk_migrator'@'%' IDENTIFIED BY '$migration_password';
GRANT ALL PRIVILEGES ON schooldesk.* TO 'schooldesk_migrator'@'%';
CREATE USER 'schooldesk_app'@'%' IDENTIFIED BY '$app_password';
GRANT SELECT, INSERT, UPDATE, DELETE ON schooldesk.* TO 'schooldesk_app'@'%';
SQL

unset migration_password app_password
