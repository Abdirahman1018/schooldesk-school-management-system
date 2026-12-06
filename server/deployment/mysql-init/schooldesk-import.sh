#!/bin/sh
set -eu
. /usr/local/lib/schooldesk-db-client.sh
schooldesk_make_defaults /run/secrets/schooldesk_migration_db_password schooldesk_migrator
trap schooldesk_remove_defaults EXIT
mysql --defaults-extra-file="$SCHOOLDESK_DEFAULTS_FILE" --binary-mode=1 --database=schooldesk
