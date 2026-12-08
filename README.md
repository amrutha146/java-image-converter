# Online Image Compression and Format Conversion System Using Java TCP Socket Programming

A lightweight, zero-dependency Java application that performs server-side **image compression** (by quality or target file size in KB) and **format conversion** (`JPG`, `PNG`, `BMP`) over a custom binary TCP socket protocol (**ICP v1**), paired with a modern browser-based web interface.

---

## Features

- **Format Conversion:** Convert images between `JPG`, `PNG`, and `BMP` (`CMD_CONVERT = 1`).
- **Quality-Based Compression:** Compress `JPG` (JPEG quality `1–100`) and `PNG` (Deflate compression level) (`CMD_COMPRESS = 2`).
- **Target-Size Compression (KB):** Automatically binary-searches JPEG quality (and downscales dimensions if needed) to fit within a user-specified byte limit (`CMD_COMPRESS_TARGET = 3`).
- **Custom Binary TCP Protocol (ICP v1):** Big-endian framing over persistent TCP sockets with a 10 MB payload limit and 30-second read timeout (see [PROTOCOL.md](PROTOCOL.md)).
- **Multi-Threaded Server:** Handles up to 10 concurrent clients using a fixed thread pool (`ImageServer`).
- **Web UI (`http://localhost:8080`):**
  - Drag-and-drop or file picker upload
  - Compress (by Quality or Target KB with presets) & Convert Format tabs
  - Side-by-side Original vs. Processed preview with size, savings, ratio, and server processing time
  - Light & Dark themes (auto-detected with manual toggle)
- **Zero External Dependencies:** Built purely with standard Java SE (`java.net`, `javax.imageio`, `com.sun.net.httpserver`).

---

## Project Structure

```text
cn-image-server/
├── Protocol.java         # ICP v1 constants, format codes, and status codes
├── ImageServer.java      # Multi-threaded TCP socket server (default port 5000)
├── ClientHandler.java    # Per-connection TCP request parser & response writer
├── ImageProcessor.java   # ImageIO encoding, compression, and target-size binary search
├── ImageClient.java      # Reusable TCP client for ICP v1 requests
├── WebServer.java        # JDK HttpServer bridging browser requests to ImageServer (port 8080)
├── index.html            # Responsive web UI with Light/Dark theme support
├── PROTOCOL.md           # Binary wire protocol specification (ICP v1)
└── README.md             # Project documentation
```

---

## Prerequisites

- **Java Development Kit (JDK) 11 or higher** (tested with OpenJDK 21).
- No Maven, Gradle, or external libraries required.

---

## How to Run

Open a terminal in the `cn-image-server` directory:

### 1. Compile
```bash
javac *.java
```

### 2. Start the TCP Image Server (Port `5000`)
```bash
java ImageServer
```
*(Optional: pass a custom port as `java ImageServer 5000`)*

### 3. Start the Web UI Server (Port `8080`)
In a second terminal:
```bash
java WebServer
```
*(Optional: `java WebServer <httpPort> <tcpHost> <tcpPort>`)*

### 4. Open in Browser
Visit **http://localhost:8080** in any web browser.

### Direct TCP Client Demo
The project also includes a command-line client that communicates with `ImageServer`
directly over a TCP socket, without the web UI:

```bash
java ImageClientDemo localhost 5000 compress input.png JPG 70 output.jpg
java ImageClientDemo localhost 5000 target input.jpg JPG 200 output.jpg
```

The final numeric argument is JPEG/PNG quality for `convert` or `compress`, and
target size in KB for `target`.

### Demonstrating Socket Programming
The networked part of this project is the custom **ICP v1** protocol between
`ImageClient` and `ImageServer`:

1. `ImageServer` opens a `ServerSocket` on TCP port `5000` and accepts connections.
2. `ImageClient` opens a `Socket`, serializes a request using `DataOutputStream`, and sends image bytes.
3. `ClientHandler` reads the framed binary request with `DataInputStream`, processes it, and sends a framed response.
4. The server uses a fixed thread pool, allowing up to ten clients to be processed concurrently.

To demonstrate communication across two computers on the same network, run
`ImageServer` on one computer, allow inbound TCP port `5000` in its firewall, and
run `ImageClientDemo <server-lan-ip> 5000 ...` from the other computer. The web
server can likewise be started with `java WebServer 8080 <server-lan-ip> 5000`.

---

## HTTP API (WebServer)

The web server exposes a single processing endpoint that forwards requests over TCP to `ImageServer` via `ImageClient`:

- **`GET /`** — Serves `index.html`.
- **`POST /api/convert`** — Accepts raw image bytes in the request body with query parameters:
  - `mode`: `compress` or `convert` (default: `convert`)
  - `format`: `JPG`, `PNG`, or `BMP`
  - `quality`: `0–100` (default: `75`)
  - `targetKb`: target max size in KB (used when `mode=compress` and `targetKb > 0`)
  - `filename`: original filename
  - `host` / `port`: target TCP `ImageServer` address (defaults: `localhost:5000`)

Response headers on `200 OK` include `X-Original-Size`, `X-New-Size`, `X-Process-Time-Ms`, and `X-Output-Filename`.

## Limits

- Input payloads are limited to 10 MB and decoded images to 40 million pixels.
- Target-size compression returns an error when the requested size cannot be achieved without shrinking below 16x16 pixels.
