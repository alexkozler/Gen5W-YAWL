# What YAWL's two packages are built with (tools/build-all.sh makes and uses the image).
FROM ubuntu:24.04
ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update \
 && apt-get install -y --no-install-recommends \
        openjdk-17-jdk-headless python3 make zip unzip openssl aapt zipalign android-sdk-platform-23 \
        ca-certificates \
 && rm -rf /var/lib/apt/lists/*
WORKDIR /src
