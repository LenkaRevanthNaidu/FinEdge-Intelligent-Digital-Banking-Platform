# syntax=docker/dockerfile:1
# Stage 1: build the jar. Maven and the source code stay behind in this stage.
FROM maven:3.9-eclipse-temurin-21-noble AS build
WORKDIR /build
ENV MAVEN_OPTS="-Xmx384m"
COPY pom.xml .
COPY src src
# The cache mount keeps downloaded libraries between builds, outside the image.
# The tests run with `mvnw verify`, because they need Docker themselves.
RUN --mount=type=cache,target=/root/.m2 mvn -B -q package -Dmaven.test.skip=true
# Splits the jar: libraries that rarely change (about 200 MB) apart from our own classes (under 2 MB).
RUN java -Djarmode=tools -jar target/*.jar extract --layers --launcher --destination layers

# Stage 2: the image that runs. Only Java, the libraries and our classes.
# Not Alpine: the embedding model's native library needs glibc, and Alpine has musl.
FROM eclipse-temurin:21-jre-noble
# Tells the image registry which repository this image belongs to.
LABEL org.opencontainers.image.source="https://github.com/LenkaRevanthNaidu/FinEdge-Intelligent-Digital-Banking-Platform."
WORKDIR /app
# Documents are saved here. Compose puts a folder of your computer in this place.
ENV KYC_STORAGE_DIR=/data/kyc
RUN mkdir -p /data/kyc && chown -R 1000:1000 /data
# One COPY is one layer. After a code change only the last one is new.
COPY --from=build /build/layers/dependencies/ ./
COPY --from=build /build/layers/spring-boot-loader/ ./
COPY --from=build /build/layers/snapshot-dependencies/ ./
COPY --from=build /build/layers/application/ ./
# Not root: someone who breaks into the app does not own the container.
USER 1000
EXPOSE 8080
# Java reads this variable by itself. The heap is a share of the container's memory limit;
# the rest is for classes, threads and the embedding model, which live outside the heap.
# Fewer memory pools for native code, because many of them waste memory in a small container.
ENV MALLOC_ARENA_MAX=2
ENV JDK_JAVA_OPTIONS="-XX:MaxRAMPercentage=35 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k"
HEALTHCHECK --interval=5s --timeout=3s --start-period=120s --retries=6 \
    CMD ["curl", "-fsS", "-o", "/dev/null", "http://localhost:8080/actuator/health/readiness"]
# The [ ] form starts Java directly, so `docker stop` reaches it and it can finish open requests.
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
