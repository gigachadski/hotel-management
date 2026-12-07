# =====================================================================
#  Багатоетапна збірка образу вебзастосунку готелю
#  docker build -t hotel-management .
# =====================================================================

# --- 1. Клієнтська частина ---
FROM node:22-alpine AS frontend
WORKDIR /src/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

# --- 2. Серверна частина ---
FROM maven:3.9-eclipse-temurin-21 AS backend
WORKDIR /src/backend
COPY backend/pom.xml ./
RUN mvn -B -q dependency:go-offline
COPY backend/src ./src
COPY --from=frontend /src/frontend/dist /src/frontend/dist
RUN mvn -B -q package -DskipTests

# --- 3. Образ для запуску ---
FROM eclipse-temurin:21-jre
RUN useradd --system --create-home --home-dir /app hotel
WORKDIR /app
COPY --from=backend /src/backend/target/hotel-management.jar /app/hotel-management.jar
RUN mkdir -p /app/data /app/logs && chown -R hotel:hotel /app
USER hotel
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75" \
    UPLOAD_DIR=/app/data/uploads \
    MAIL_OUTBOX_DIR=/app/data/mail-outbox \
    LOG_PATH=/app/logs
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/hotel-management.jar"]
