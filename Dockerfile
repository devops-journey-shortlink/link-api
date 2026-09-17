FROM maven:3.9-eclipse-temurin-21@sha256:a972570be789ee5c9fa23446a8914ac7327560b5c022f662cfa9452aef829f18 AS builder
WORKDIR /app
COPY ["pom.xml", "mvnw", "./"]
COPY [".mvn", ".mvn"]
RUN ./mvnw dependency:go-offline


COPY src src
RUN ./mvnw package

FROM eclipse-temurin:21-jre@sha256:a80c51f2d09a3e7e00d521f1c817bbceb6b3be94109b4a784d46078099882dda
WORKDIR /app
COPY --from=builder /app/target/*.jar app.jar
RUN groupadd --system app && useradd --system --gid app app
USER app
CMD ["java", "-jar", "app.jar"]

EXPOSE 8080
