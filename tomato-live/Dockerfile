

FROM eclipse-temurin:25-jdk AS build

WORKDIR /app

# Copy Maven wrapper and project configuration
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./

RUN chmod +x mvnw

# Download dependencies
RUN ./mvnw dependency:go-offline -B

# Copy source code
COPY src ./src

# Build Spring Boot executable JAR
RUN ./mvnw clean package -DskipTests -B



FROM eclipse-temurin:25-jre

WORKDIR /app

COPY --from=build /app/target/*.jar app.jar

# Render uses PORT environment variable
EXPOSE 10000

ENTRYPOINT ["java", "-jar", "app.jar"]
