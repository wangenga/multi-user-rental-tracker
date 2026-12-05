# syntax=docker/dockerfile:1

# Build:  docker build -t rental-tracker .
# Run:    docker run -it -v rental-tracker-data:/app/data rental-tracker
# The database and the log live on the volume, so they survive stopping, removing,
# rebuilding or upgrading the container.

# ---------- stage 1: compile the app and build the sample database ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Dependencies first, in their own layer, so a code change doesn't download them again
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

# Tests run with `mvn test` on your machine; the image only needs the app and its runtime libraries
COPY src ./src
RUN mvn -B -q package -DskipTests \
 && mvn -B -q dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/lib \
 && cp target/rental-tracker-*.jar target/app.jar

# The sample database: the app creates the tables, then sample-data.sql fills them.
# Done here so a sample file that no longer fits the schema fails the build, not someone's first run.
COPY sample-data.sql .
RUN apt-get update \
 && apt-get install -y --no-install-recommends sqlite3 \
 && rm -rf /var/lib/apt/lists/* \
 && java -cp "target/app.jar:target/lib/*" com.rentaltracker.Main seed/multiUser.db < /dev/null > /dev/null \
 && sqlite3 -bail -cmd "PRAGMA foreign_keys = ON" seed/multiUser.db < sample-data.sql \
 && rm seed/rental-tracker.log

# ---------- stage 2: just a Java runtime and the app ----------
FROM eclipse-temurin:21-jre
WORKDIR /app

# Run as an ordinary user, not root. /app/data is created here owned by that user,
# and a new named volume mounted on it takes that ownership.
RUN useradd --system --uid 10001 --home-dir /app --shell /usr/sbin/nologin app \
 && mkdir -p /app/data \
 && chown app:app /app/data

COPY --from=build /build/target/app.jar /app/app.jar
COPY --from=build /build/target/lib /app/lib
COPY --from=build /build/seed/multiUser.db /app/seed/multiUser.db
COPY docker-entrypoint.sh /app/docker-entrypoint.sh

USER app

# The log file is written next to the database, so it lands on the volume too
ENV DB_PATH=/app/data/multiUser.db \
    SEED_SAMPLE_DATA=false
VOLUME /app/data

# sh runs the script, so it works even if a checkout lost the file's execute bit
ENTRYPOINT ["sh", "/app/docker-entrypoint.sh"]
