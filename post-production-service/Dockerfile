# Build stage
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app

# Install parent POM only (skip module resolution)
COPY pom.xml /app/
RUN mvn -N install -q

# Copy only post-production-service
COPY observability-common /app/observability-common
WORKDIR /app/observability-common
RUN mvn -q -DskipTests install
WORKDIR /app
COPY post-production-service /app/post-production-service

# Build from post-production-service directory directly
WORKDIR /app/post-production-service
RUN mvn -q -DskipTests package

# Runtime stage
FROM eclipse-temurin:17-jre
WORKDIR /app
# ffmpeg is invoked by FfmpegClipProcessor via ProcessBuilder: replacing a shot's audio with the
# recorded take, stripping it, and joining every shot into the film. Pure CPU work, no GPU. Same
# reasoning and same layer shape as video-generation-service, whose Dockerfile says the rest.
RUN apt-get update && apt-get install -y --no-install-recommends ffmpeg fontconfig && rm -rf /var/lib/apt/lists/*
# Caption lettering (CaptionFont): display, script and Devanagari faces, all SIL OFL (licenses/).
# libass finds them through fontconfig, so the cache is rebuilt once here, not on every burn-in.
COPY post-production-service/fonts /usr/share/fonts/truetype/dalai
RUN fc-cache -f /usr/share/fonts/truetype/dalai
# Invitation card videos (CardVideoRenderer): headless Chrome records the couple's card page, which
# loads its own web fonts; Noto covers Indian scripts and emoji the page falls back to. Google's
# .deb, not Ubuntu's chromium (a snap, which does not run in a container).
RUN apt-get update && apt-get install -y --no-install-recommends wget ca-certificates fonts-noto-core fonts-noto-color-emoji \
    && wget -q -O /tmp/chrome.deb https://dl.google.com/linux/direct/google-chrome-stable_current_amd64.deb \
    && apt-get install -y --no-install-recommends /tmp/chrome.deb \
    && rm -f /tmp/chrome.deb && rm -rf /var/lib/apt/lists/*
ENV CHROME_BIN=/usr/bin/google-chrome
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:+UseG1GC"
COPY --from=build /app/post-production-service/target/post-production-service-*.jar /app/app.jar
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar"]
