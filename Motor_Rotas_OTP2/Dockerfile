# OpenTripPlanner 2.10.0 + Java 25 (versao estavel, sem usar :latest)
# O grafo e os GTFS ficam fora da imagem Docker, na pasta ./data.
FROM alpine:3.22 AS download
ARG OTP_VERSION=2.10.0
RUN apk add --no-cache ca-certificates curl \
    && curl --fail --location --retry 3 \
       "https://repo.maven.apache.org/maven2/org/opentripplanner/otp-shaded/${OTP_VERSION}/otp-shaded-${OTP_VERSION}.jar" \
       -o /tmp/otp.jar \
    && test -s /tmp/otp.jar

FROM eclipse-temurin:25-jre
WORKDIR /var/opentripplanner
COPY --from=download /tmp/otp.jar /opt/otp/otp.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/opt/otp/otp.jar"]

