# Same official multi-arch image successfully built in CI on both platforms.
ARG BASE=postgres:16-alpine@sha256:f2f98726820d0342055351c6e9d36e705f5bfffb3dd53ff556325114b08afb6d
FROM ${BASE} AS builder
ARG VECTOR_COMMIT=f37c13f68b57d2c3472b2214fbcff699d6d34876
RUN apk add --no-cache build-base git linux-headers
RUN git init /tmp/vector && cd /tmp/vector && \
    git fetch --depth=1 https://github.com/pgvector/pgvector.git "$VECTOR_COMMIT" && \
    git checkout --detach FETCH_HEAD && test "$(git rev-parse HEAD)" = "$VECTOR_COMMIT" && \
    make -j2 OPTFLAGS="" with_llvm=no && make install DESTDIR=/out OPTFLAGS="" with_llvm=no

FROM ${BASE} AS runtime
# Replace the upstream Go executable with a real, non-symlink Alpine C binary.
RUN apk upgrade --no-cache && apk add --no-cache su-exec && \
    rm -f /usr/local/bin/gosu /usr/local/bin/su-exec
RUN install -m 0755 /sbin/su-exec /usr/local/bin/gosu && \
    test ! -L /usr/local/bin/gosu && cmp /sbin/su-exec /usr/local/bin/gosu && \
    test "$(gosu postgres id -u)" = "$(id -u postgres)" && \
    test "$(gosu postgres id -g)" = "$(id -g postgres)" && \
    test "$(id -u postgres)" != 0
COPY --from=builder /out/ /

# Copy the complete effective filesystem, including the APK database.
# Do not ship the old base layers containing the removed Go executable.
FROM scratch
COPY --from=runtime / /
# Preserve the upstream runtime contract: initdb, volumes, stop signal and entrypoint.
ENV PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
    LANG=en_US.utf8 \
    PG_MAJOR=16 \
    PG_VERSION=16.16 \
    PGDATA=/var/lib/postgresql/data
RUN ["/bin/sh", "-ec", "test ! -L /usr/local/bin/gosu && cmp /sbin/su-exec /usr/local/bin/gosu && test -s /lib/apk/db/installed && test \"$(gosu postgres id -u)\" = \"$(id -u postgres)\" && postgres --version"]
VOLUME ["/var/lib/postgresql/data"]
ENTRYPOINT ["docker-entrypoint.sh"]
STOPSIGNAL SIGINT
EXPOSE 5432
CMD ["postgres"]
