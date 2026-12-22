FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/news-backend-*.jar app.jar
# Render's free instance has 512 MB RAM and a fraction of a CPU:
#  - SerialGC + small thread stacks keep memory low
#  - TieredStopAtLevel=1 (C1 only) starts faster and burns less CPU; this app is I/O bound
#  - -Xshare:auto uses the JDK's built-in class-data archive for quicker class loading
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k -Xshare:auto"
EXPOSE 8080
CMD ["java", "-jar", "app.jar"]
