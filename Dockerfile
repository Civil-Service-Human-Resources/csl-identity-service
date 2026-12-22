FROM maven:3.10.2-amazoncorretto-25 AS debug

WORKDIR /workspace/app

COPY . .

FROM debug AS develop

RUN mvn clean package -DskipTests

CMD ["java", "-jar", "/workspace/app/target/csl-identity-service-0.0.1-SNAPSHOT.jar"]

FROM amazoncorretto:25.0.5-alpine3.24 AS production

ARG JAR_DIR=/workspace/app/target

COPY --from=develop ${JAR_DIR}/csl-identity-service-0.0.1-SNAPSHOT.jar /data/app.jar

# Add AppInsights config and agent jar
ADD lib/AI-Agent.xml /opt/appinsights/AI-Agent.xml
ADD https://github.com/microsoft/ApplicationInsights-Java/releases/download/3.7.10/applicationinsights-agent-3.7.10.jar /opt/appinsights/applicationinsights-agent.jar

CMD ["java", "-javaagent:/opt/appinsights/applicationinsights-agent.jar", "-jar", "/data/app.jar"]