# Jenkins with everything the pipeline uses. Where an official image already has a tool,
# the tool is copied from it.
FROM maven:3.10.3-eclipse-temurin-25 AS maven
FROM docker:29.10.2-cli AS docker
FROM prom/prometheus:v3.13.7 AS prometheus
FROM prom/alertmanager:v0.35.1 AS alertmanager

FROM jenkins/jenkins:2.580.3-lts-jdk25

USER root

COPY --from=maven /usr/share/maven /opt/maven
COPY --from=prometheus /bin/promtool /usr/local/bin/promtool
COPY --from=alertmanager /bin/amtool /usr/local/bin/amtool
COPY --from=docker /usr/local/bin/docker /usr/local/bin/docker
COPY --from=docker /usr/local/libexec/docker/cli-plugins /usr/local/libexec/docker/cli-plugins

# Ant has no official image. The checksums make the build fail if a download was changed.
# Gradle isn't here: the project's own wrapper (gradlew) downloads it.
ARG ANT_VERSION=1.10.18
ARG ANT_SHA512=c510d744876d8da48dabc9495b023b6ec5284a0f18b40ee50d98ce099e791ca5c73e3cd4c80d3c90d3efc03f9620be43aad0a373ed47198284f7e3373e0db2c3
ARG IVY_VERSION=2.6.0
ARG IVY_SHA256=7e14fe77306a8cc71197cb3f1681e9e673ccc04254a5ede7e848e2248491ec78
RUN set -eu; \
    curl -fsSL -o /tmp/ant.tar.gz "https://archive.apache.org/dist/ant/binaries/apache-ant-${ANT_VERSION}-bin.tar.gz"; \
    echo "${ANT_SHA512}  /tmp/ant.tar.gz" | sha512sum -c -; \
    mkdir /opt/ant; \
    tar -xzf /tmp/ant.tar.gz -C /opt/ant --strip-components=1; \
    rm /tmp/ant.tar.gz; \
    curl -fsSL -o /opt/ant/lib/ivy.jar "https://repo1.maven.org/maven2/org/apache/ivy/ivy/${IVY_VERSION}/ivy-${IVY_VERSION}.jar"; \
    echo "${IVY_SHA256}  /opt/ant/lib/ivy.jar" | sha256sum -c -

ENV ANT_HOME=/opt/ant
ENV PATH="/opt/maven/bin:/opt/ant/bin:${PATH}"

# The Git history of the project is mounted in /repo and belongs to another user. Git refuses to read
# such folders unless they are listed here.
RUN git config --system --add safe.directory /repo \
 && git config --system --add safe.directory /repo/.git

USER jenkins

COPY plugins.txt /usr/share/jenkins/ref/plugins.txt
RUN jenkins-plugin-cli --plugin-file /usr/share/jenkins/ref/plugins.txt

COPY jenkins.yaml /usr/share/jenkins/jenkins.yaml
ENV CASC_JENKINS_CONFIG=/usr/share/jenkins/jenkins.yaml
# No setup wizard: jenkins.yaml configures everything. The second option lets the job read
# the repository from a local folder, which the Git plugin blocks by default.
ENV JAVA_OPTS="-Djenkins.install.runSetupWizard=false -Dhudson.plugins.git.GitSCM.ALLOW_LOCAL_CHECKOUT=true"
