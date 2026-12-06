#!/bin/sh
set -eu
. /usr/local/lib/schooldesk-db-client.sh
schooldesk_make_defaults /run/secrets/schooldesk_migration_db_password schooldesk_migrator
trap schooldesk_remove_defaults EXIT
mysql --defaults-extra-file="$SCHOOLDESK_DEFAULTS_FILE" --batch --skip-column-names \
    --execute="SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'schooldesk'"
