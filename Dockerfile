FROM gradle:8.13-jdk21 AS build

WORKDIR /workspace
COPY . .
RUN gradle --no-daemon clean build

FROM eclipse-temurin:21-jre-alpine AS runtime

WORKDIR /app
RUN addgroup -S allowance \
    && adduser -S -G allowance allowance \
    && mkdir -p /var/lib/allowance \
    && chown -R allowance:allowance /app /var/lib/allowance
COPY --from=build --chown=allowance:allowance /workspace/build/libs/allowance-1.0.0.jar /app/allowance.jar

USER allowance
ENV ALLOWANCE_DATA_FILE=/var/lib/allowance/allowance-ledger.json
EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/allowance.jar"]
