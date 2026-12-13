# Build the Ktor server and package it as a runnable distribution.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY . .
RUN chmod +x gradlew
RUN ./gradlew --version
RUN ./gradlew installDist --no-daemon

# Runtime image: Vercel Functions forward HTTP traffic to $PORT (default 80).
FROM eclipse-temurin:21-jre
ENV PORT=80
WORKDIR /app
COPY --from=build /workspace/build/install/sdui_frontend/ ./
EXPOSE 80
CMD ["bin/sdui_frontend"]
