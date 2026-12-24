# syntax=docker/dockerfile:1
# One image: the Spring Boot service, with the built web app inside it.
FROM node:22-alpine AS web
WORKDIR /src
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend .
RUN npm run build

FROM maven:3.9-eclipse-temurin-21 AS api
WORKDIR /src
COPY backend/pom.xml backend/.mvn/mirror-settings.xml ./
COPY backend/src src
COPY --from=web /src/dist src/main/resources/static
# Maven Central rate-limits shared build servers, so fall back to a mirror if it refuses.
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -q -DskipTests package \
 || mvn -B -ntp -q -DskipTests -s mirror-settings.xml package
RUN java -Djarmode=tools -jar target/kulvriksha.jar extract --destination /app && mv /app/kulvriksha.jar /app/app.jar

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=api /app .
RUN addgroup -S app && adduser -S app -G app && mkdir -p /data/uploads && chown -R app:app /app /data
USER app
# Sized for a 512 MB, fraction-of-a-CPU instance: small heap, cheap GC, fast start.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k" \
    APP_STORAGE_DIR=/data/uploads
# Start once without a database and save the loaded classes, which makes real starts much faster.
# The dev profile applies to this one command only; the image itself runs with production rules.
RUN SPRING_PROFILES_ACTIVE=dev java -XX:ArchiveClassesAtExit=app.jsa -Dspring.context.exit=onRefresh \
      -Dspring.flyway.enabled=false -Dspring.jpa.hibernate.ddl-auto=none \
      -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect \
      -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
      -jar app.jar >/dev/null && test -s app.jsa
EXPOSE 8080
CMD ["java", "-XX:SharedArchiveFile=app.jsa", "-jar", "app.jar"]
