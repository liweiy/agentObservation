FROM eclipse-temurin:21-jre
ARG MODULE
COPY --chown=10001:10001 ${MODULE}/target/${MODULE}.jar /app.jar
USER 10001:10001
ENTRYPOINT ["java","-jar","/app.jar"]
