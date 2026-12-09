# Pipeline Camel + Kafka do PentaMove – "Worker Pool" do diagrama de deployment do M2.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src src
RUN mvn -q -B package -DskipTests dependency:copy-dependencies -DoutputDirectory=target/lib

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/pipeline-0.0.1-SNAPSHOT.jar app.jar
COPY --from=build /app/target/lib lib
ENTRYPOINT ["java", "-cp", "app.jar:lib/*", "pt.pentamove.pipeline.PipelineApp"]
