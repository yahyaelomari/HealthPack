# One recipe for every service, run from the project folder after ./mvnw package:
#   docker build -f infra/Dockerfile --build-arg SERVICE=patient-service -t healthpack/patient-service .
# It packs the jar Maven already built and tested, so the image holds exactly what CI checked.
# The Java image is the one the ZAP scans run on (JRE_IMAGE in quality/images.env). Update both together.
FROM eclipse-temurin@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a AS layers
ARG SERVICE
WORKDIR /build
COPY services/${SERVICE}/target/${SERVICE}-*.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination layers

FROM eclipse-temurin@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a
RUN useradd --system --no-create-home --shell /usr/sbin/nologin healthpack
WORKDIR /app
# What changes least comes first: a new version of a service then uploads only its own small last layer
COPY --from=layers /build/layers/dependencies/ ./
COPY --from=layers /build/layers/spring-boot-loader/ ./
COPY --from=layers /build/layers/snapshot-dependencies/ ./
COPY --from=layers /build/layers/application/ ./
USER healthpack
# The heap follows the container's memory limit instead of the machine's memory. Java needs more than 300 MB beside it, and
# Linux kills a container that goes over its limit: docs/load-tests.md
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=40 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
