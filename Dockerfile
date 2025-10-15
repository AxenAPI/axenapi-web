# Use OpenJDK 22 as the base image
FROM nexus-common.ru-central1.internal:5000/base/openjdk:22-slim
MAINTAINER axenix_innovation

WORKDIR /app

# Сейчас генерируется 2 артефакта
# build/libs/axenapi-web-X.X.X[-SNAPSHOT]-plain.jar
# build/libs/axenapi-web-X.X.X[-SNAPSHOT].jar
COPY build/libs/axenapi-web-*.jar app.jar

EXPOSE 50001/tcp

ENTRYPOINT ["java", "-jar", "app.jar"]
