ARG BASE=flyway/flyway:13.12.1@sha256:3b4fae57858ee25735230e42f426fd200144fedbe692ea7789aa3e50a7c11657
FROM ${BASE}
ARG ORIGINAL_USER=0
USER 0
RUN apt-get update && apt-get upgrade -y --no-install-recommends && rm -rf /var/lib/apt/lists/* && \
    rm -rf /flyway/drivers/couchbase /flyway/drivers/gcp && \
    rm -f /flyway/drivers/databricks-jdbc-3.4.2.jar /flyway/drivers/mssql-jdbc-12.10.2.jre11.jar
USER ${ORIGINAL_USER}
