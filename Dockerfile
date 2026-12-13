FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -q -B dependency:resolve dependency:resolve-plugins
COPY src ./src
RUN mvn -q -B package

FROM quay.io/wildfly/wildfly:35.0.1.Final-jdk17
COPY --from=build --chown=jboss:root /build/target/routes.war /opt/jboss/wildfly/standalone/deployments/routes.war
RUN /opt/jboss/wildfly/bin/add-user.sh -a -u alice -p Alice123! -g user -s \
    && /opt/jboss/wildfly/bin/add-user.sh -a -u bob -p Bob12345! -g user -s \
    && /opt/jboss/wildfly/bin/add-user.sh -a -u admin -p Admin123! -g admin,user -s \
    && /opt/jboss/wildfly/bin/add-user.sh -a -u admin2 -p Admin234! -g admin,user -s
EXPOSE 8080
