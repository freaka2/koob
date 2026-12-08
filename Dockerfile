# Image de la version hébergée de koob.
#   docker build -t koob .
#   docker run -p 8080:8080 -v koob-donnees:/data -e KOOB_ADMIN_JETON=... koob

# 1. Compilation (les tests sont joués par la CI ; -DskipTests garde la construction rapide)
FROM maven:3.9-eclipse-temurin-21 AS construction
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests && cp target/koob-*.jar /src/koob.jar

# 2. Exécution : JRE seul, utilisateur sans privilèges, données dans un volume
FROM eclipse-temurin:21-jre
RUN groupadd --system koob && useradd --system --gid koob --home-dir /app --shell /usr/sbin/nologin koob \
    && mkdir -p /app /data && chown koob:koob /data
WORKDIR /app
COPY --from=construction /src/koob.jar /app/koob.jar
USER koob
VOLUME /data
EXPOSE 8080
ENV SPRING_PROFILES_ACTIVE=heberge \
    KOOB_DONNEES=/data \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60"
ENTRYPOINT ["java", "-jar", "/app/koob.jar"]
