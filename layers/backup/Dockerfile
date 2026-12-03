FROM postgres:17-alpine

RUN apk add --no-cache age aws-cli rclone curl \
    && addgroup -S backup && adduser -S -G backup -u 10001 backup

COPY apps/backup-agent/backup.sh /usr/local/bin/backup.sh
RUN chmod 0555 /usr/local/bin/backup.sh

USER 10001:10001
ENTRYPOINT ["/usr/local/bin/backup.sh"]
