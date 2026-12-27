# Free, local speech-to-text server (whisper.cpp). No account, no API key.
#
#   docker build -t nexforge-whisper ./whisper
#   docker run -d --name nexforge-whisper --restart unless-stopped \
#       -p 127.0.0.1:8178:8178 nexforge-whisper
#
# Pick another model at build time (see the table in the guide):
#   docker build --build-arg MODEL=small -t nexforge-whisper ./whisper

FROM debian:bookworm-slim AS build

ARG MODEL=base.en

RUN apt-get update \
 && apt-get install -y --no-install-recommends build-essential cmake git curl ca-certificates \
 && rm -rf /var/lib/apt/lists/*

WORKDIR /src
RUN git clone --depth 1 https://github.com/ggml-org/whisper.cpp .

# Static build: one self-contained binary
RUN cmake -B build -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF \
 && cmake --build build -j --target whisper-server

RUN sh ./models/download-ggml-model.sh ${MODEL}


FROM debian:bookworm-slim

ARG MODEL=base.en
ENV MODEL=${MODEL}
ENV WHISPER_THREADS=4

# ffmpeg lets the server read mp3, m4a, ogg, webm ... (not only wav)
RUN apt-get update \
 && apt-get install -y --no-install-recommends ffmpeg libgomp1 ca-certificates \
 && rm -rf /var/lib/apt/lists/*

COPY --from=build /src/build/bin/whisper-server /usr/local/bin/whisper-server
COPY --from=build /src/models/ggml-${MODEL}.bin /models/ggml-${MODEL}.bin

# The server accepts uploaded files and runs ffmpeg on them, so never run it as root.
RUN useradd --create-home --shell /usr/sbin/nologin whisper
USER whisper

EXPOSE 8178

# Bound to all interfaces INSIDE the container only. "docker run -p 127.0.0.1:..."
# keeps it unreachable from the network.
CMD whisper-server -m /models/ggml-${MODEL}.bin --host 0.0.0.0 --port 8178 --convert --tmp-dir /tmp -t ${WHISPER_THREADS}