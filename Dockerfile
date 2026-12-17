# Image de la version hébergée de koob.
#   docker build -t koob .
#   docker run -p 8080:8080 -v koob-donnees:/data -e KOOB_ADMIN_JETON=... koob

# 1. Compilation (les tests sont joués par la CI ; -DskipTests garde la construction rapide)
FROM maven:3.10.0-eclipse-temurin-27 AS construction
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests && cp target/koob-*.jar /src/koob.jar
# Extension httpfs de DuckDB : elle fournit le chiffrement en écriture des bases des espaces. DuckDB la
# téléchargerait au premier usage dans ~/.duckdb, impossible dans un conteneur en lecture seule : on l'installe ici.
RUN printf '%s\n' \
      'try (var c = new org.duckdb.DuckDBDriver().connect("jdbc:duckdb:", new java.util.Properties()); var s = c.createStatement()) { s.execute("INSTALL httpfs"); }' \
      '/exit' > /tmp/extensions.jsh \
    && jshell --class-path "$(ls /root/.m2/repository/org/duckdb/duckdb_jdbc/*/duckdb_jdbc-*.jar | head -1)" /tmp/extensions.jsh \
    && ls /root/.duckdb/extensions/*/*/httpfs.duckdb_extension

# 2. Exécution : JRE seul, utilisateur sans privilèges, données dans un volume
FROM eclipse-temurin:21-jre
# Correctifs de sécurité publiés depuis la construction de l'image de base (vérifiés par Trivy en CI).
RUN apt-get update && apt-get upgrade -y --no-install-recommends && rm -rf /var/lib/apt/lists/*
# Pebble (gestionnaire de services Canonical, binaire Go livré avec l'image de base) ne sert pas : koob est lancé
# directement par java. Le retirer évite d'embarquer les failles de sa bibliothèque Go en attendant une image corrigée.
RUN rm -f /usr/bin/pebble
RUN groupadd --system koob && useradd --system --gid koob --home-dir /app --shell /usr/sbin/nologin koob \
    && mkdir -p /app /data && chown koob:koob /data
WORKDIR /app
COPY --from=construction /src/koob.jar /app/koob.jar
# Répertoire personnel de l'utilisateur koob : DuckDB y cherche ses extensions.
COPY --from=construction --chown=koob:koob /root/.duckdb /app/.duckdb
USER koob
VOLUME /data
EXPOSE 8080
ENV SPRING_PROFILES_ACTIVE=heberge \
    HOME=/app \
    KOOB_DONNEES=/data \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60"
ENTRYPOINT ["java", "-jar", "/app/koob.jar"]
