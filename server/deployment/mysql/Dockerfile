FROM mysql:8.4
COPY mysql-init/10-create-app-users.sh /docker-entrypoint-initdb.d/10-create-app-users.sh
COPY mysql-init/schooldesk-db-client.sh /usr/local/lib/schooldesk-db-client.sh
COPY mysql-init/schooldesk-dump.sh /usr/local/bin/schooldesk-dump
COPY mysql-init/schooldesk-check-empty.sh /usr/local/bin/schooldesk-check-empty
COPY mysql-init/schooldesk-import.sh /usr/local/bin/schooldesk-import
RUN chmod 0555 /docker-entrypoint-initdb.d/10-create-app-users.sh \
    /usr/local/lib/schooldesk-db-client.sh /usr/local/bin/schooldesk-dump \
    /usr/local/bin/schooldesk-check-empty /usr/local/bin/schooldesk-import
