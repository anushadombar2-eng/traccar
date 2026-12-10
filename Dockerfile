# syntax=docker/dockerfile:1

FROM eclipse-temurin:21-jdk AS backend-build
WORKDIR /workspace/backend
COPY backend/ ./
RUN ./gradlew clean assemble --no-daemon

FROM node:22-bookworm-slim AS frontend-build
WORKDIR /workspace/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM eclipse-temurin:21-jre
WORKDIR /opt/traccar

COPY --from=backend-build /workspace/backend/target/tracker-server.jar ./tracker-server.jar
COPY --from=backend-build /workspace/backend/target/lib ./lib
COPY --from=backend-build /workspace/backend/schema ./schema
COPY --from=backend-build /workspace/backend/templates ./templates
COPY --from=frontend-build /workspace/frontend/build ./web
COPY config/traccar.xml ./conf/traccar.xml

RUN mkdir -p data logs media

EXPOSE 8082

ENTRYPOINT ["java", "-XX:+ExitOnOutOfMemoryError", "-jar", "tracker-server.jar"]
CMD ["conf/traccar.xml"]