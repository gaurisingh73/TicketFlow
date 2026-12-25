FROM maven:3.9.9-eclipse-temurin-21 AS build
ARG SERVICE
WORKDIR /app
COPY pom.xml .
COPY common/pom.xml common/pom.xml
COPY user-service/pom.xml user-service/pom.xml
COPY booking-service/pom.xml booking-service/pom.xml
COPY payment-service/pom.xml payment-service/pom.xml
COPY notification-service/pom.xml notification-service/pom.xml
COPY common/src common/src
COPY user-service/src user-service/src
COPY booking-service/src booking-service/src
COPY payment-service/src payment-service/src
COPY notification-service/src notification-service/src
RUN mvn -B -ntp -pl "${SERVICE}" -am -DskipTests package && cp "${SERVICE}/target/${SERVICE}-1.0.0.jar" /tmp/app.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /tmp/app.jar app.jar
EXPOSE 8081 8082 8083 8084 9091
ENTRYPOINT ["java","-jar","app.jar"]
