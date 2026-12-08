// Reconstructed from the project's WebServer.class using CFR decompiler.
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;

/** HTTP entry point for the browser UI; forwards image work to ImageServer over TCP. */
public class WebServer {
    public static final int DEFAULT_HTTP_PORT = 8080;

    public static void main(String[] stringArray) throws IOException {
        // Configure the HTTP port and the host/port of the separate TCP image server.
        int n = stringArray.length > 0 ? Integer.parseInt(stringArray[0]) : 8080;
        String string = stringArray.length > 1 ? stringArray[1] : "localhost";
        int n2 = stringArray.length > 2 ? Integer.parseInt(stringArray[2]) : 5000;
        HttpServer httpServer = HttpServer.create(new InetSocketAddress(n), 0);
        httpServer.setExecutor(Executors.newFixedThreadPool(10));
        httpServer.createContext("/", httpExchange -> WebServer.handleIndex(httpExchange));
        httpServer.createContext("/api/convert", httpExchange -> WebServer.handleConvert(httpExchange, string, n2));
        httpServer.start();
        System.out.println("Web UI available at http://localhost:" + n + " (bridging to TCP ImageServer at " + string + ":" + n2 + ")");
    }

    private static void handleIndex(HttpExchange httpExchange) throws IOException {
        byte[] byArray;
        if (!"GET".equalsIgnoreCase(httpExchange.getRequestMethod())) {
            WebServer.sendJsonError(httpExchange, 405, -1, "Method not allowed");
            return;
        }
        String string = httpExchange.getRequestURI().getPath();
        if (!"/".equals(string) && !"/index.html".equals(string)) {
            WebServer.sendJsonError(httpExchange, 404, -1, "Not found");
            return;
        }
        try (InputStream input = WebServer.class.getResourceAsStream("index.html")) {
            if (input == null) {
                WebServer.sendJsonError(httpExchange, 500, -1, "index.html not found on classpath");
                return;
            }
            byArray = input.readAllBytes();
        }
        httpExchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        httpExchange.sendResponseHeaders(200, byArray.length);
        try (OutputStream output = httpExchange.getResponseBody()) {
            output.write(byArray);
        }
    }

    private static void handleConvert(HttpExchange httpExchange, String string, int n) throws IOException {
        byte[] byArray;
        int n2;
        if (!"POST".equalsIgnoreCase(httpExchange.getRequestMethod())) {
            WebServer.sendJsonError(httpExchange, 405, -1, "Use POST /api/convert");
            return;
        }
        Map<String, String> map = WebServer.parseQuery(httpExchange.getRequestURI().getRawQuery());
        String string2 = map.getOrDefault("host", string).trim();
        if (string2.isEmpty()) {
            string2 = string;
        }
        if ((n2 = WebServer.parseIntOrNull(map.get("port"), n)) < 1 || n2 > 65535) {
            WebServer.sendJsonError(httpExchange, 400, 4, "Invalid TCP server port");
            return;
        }
        Byte by = WebServer.parseFormat(map.getOrDefault("format", "JPG"));
        if (by == null) {
            WebServer.sendJsonError(httpExchange, 400, 1, "Unsupported target format (use JPG, PNG, or BMP)");
            return;
        }
        int n3 = WebServer.parseIntOrNull(map.get("quality"), 75);
        if (n3 < 0 || n3 > 100) {
            WebServer.sendJsonError(httpExchange, 400, 4, "Quality must be between 0 and 100");
            return;
        }
        String string3 = map.getOrDefault("filename", "image").trim();
        if (string3.isEmpty()) {
            string3 = "image";
        }
        if ((byArray = WebServer.readLimited(httpExchange.getRequestBody(), 0xA00001)).length == 0) {
            WebServer.sendJsonError(httpExchange, 400, 4, "Empty image payload");
            return;
        }
        if (byArray.length > 0xA00000) {
            WebServer.sendJsonError(httpExchange, 413, 3, "Image exceeds max size of 10485760 bytes (10 MB)");
            return;
        }
        // Bridge HTTP to TCP: ImageClient opens the socket, sends ICP v1, and
        // returns the converted bytes which this handler writes to the browser.
        try (ImageClient imageClient = new ImageClient(string2, n2);){
            String string4 = map.getOrDefault("mode", "convert").trim().toLowerCase();
            int n4 = WebServer.parseIntOrNull(map.get("targetKb"), 0);
            ImageClient.Result result = "compress".equals(string4) && n4 > 0 ? imageClient.compressToSize(string3, byArray, by, n4 * 1024) : ("compress".equals(string4) ? imageClient.compress(string3, byArray, by, n3) : imageClient.convert(string3, byArray, by, n3));
            if (result.status != 0) {
                int n5 = result.status == 3 ? 413 : 400;
                WebServer.sendJsonError(httpExchange, n5, result.status, result.error != null ? result.error : "Conversion failed");
                return;
            }
            String string5 = Protocol.formatName(by);
            String string6 = string3.replaceFirst("\\.[^.]+$", "");
            String string7 = string6 + "_converted." + string5;
            Headers headers = httpExchange.getResponseHeaders();
            headers.set("Content-Type", WebServer.mimeType(string5));
            headers.set("Content-Disposition", "inline; filename=\"" + string7.replace("\"", "_") + "\"");
            headers.set("X-Original-Size", String.valueOf(result.originalSize));
            headers.set("X-New-Size", String.valueOf(result.newSize));
            headers.set("X-Process-Time-Ms", String.valueOf(result.timeMs));
            headers.set("X-Output-Filename", string7);
            headers.set("X-Tcp-Rtt-Ms", String.valueOf(result.rttMs));
            headers.set("X-Tcp-Cmd", String.valueOf(result.cmd));
            headers.set("X-Tcp-Req-Bytes", String.valueOf(result.requestBytes));
            headers.set("X-Tcp-Res-Bytes", String.valueOf(13 + result.newSize));
            httpExchange.sendResponseHeaders(200, result.data.length);
            try (OutputStream outputStream = httpExchange.getResponseBody();){
                outputStream.write(result.data);
            }
        }
        catch (IOException iOException) {
            WebServer.sendJsonError(httpExchange, 502, -1, "Could not reach TCP ImageServer at " + string2 + ":" + n2 + " (" + iOException.getMessage() + ")");
        }
    }

    private static byte[] readLimited(InputStream inputStream, int n) throws IOException {
        int n2;
        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        byte[] byArray = new byte[8192];
        int n3 = 0;
        while ((n2 = inputStream.read(byArray)) != -1) {
            if ((n3 += n2) > n) {
                byteArrayOutputStream.write(byArray, 0, n2 - (n3 - n));
                break;
            }
            byteArrayOutputStream.write(byArray, 0, n2);
        }
        return byteArrayOutputStream.toByteArray();
    }

    private static Map<String, String> parseQuery(String string) {
        HashMap<String, String> hashMap = new HashMap<String, String>();
        if (string == null || string.isEmpty()) {
            return hashMap;
        }
        for (String string2 : string.split("&")) {
            int n = string2.indexOf(61);
            String string3 = n >= 0 ? string2.substring(0, n) : string2;
            String string4 = n >= 0 ? string2.substring(n + 1) : "";
            hashMap.put(WebServer.urlDecode(string3), WebServer.urlDecode(string4));
        }
        return hashMap;
    }

    private static String urlDecode(String string) {
        return URLDecoder.decode(string, StandardCharsets.UTF_8);
    }

    private static Byte parseFormat(String string) {
        if (string == null) {
            return null;
        }
        switch (string.trim().toUpperCase()) {
            case "1": 
            case "JPG": 
            case "JPEG": {
                return (byte)1;
            }
            case "2": 
            case "PNG": {
                return (byte)2;
            }
            case "3": 
            case "BMP": {
                return (byte)3;
            }
        }
        return null;
    }

    private static int parseIntOrNull(String string, int n) {
        if (string == null || string.trim().isEmpty()) {
            return n;
        }
        try {
            return Integer.parseInt(string.trim());
        }
        catch (NumberFormatException numberFormatException) {
            return -1;
        }
    }

    private static String mimeType(String string) {
        switch (string) {
            case "jpg": {
                return "image/jpeg";
            }
            case "png": {
                return "image/png";
            }
            case "bmp": {
                return "image/bmp";
            }
        }
        return "application/octet-stream";
    }

    private static void sendJsonError(HttpExchange httpExchange, int n, int n2, String string) throws IOException {
        byte[] byArray = ("{\"error\":\"" + WebServer.escapeJson(string) + "\",\"status\":" + n2 + "}").getBytes(StandardCharsets.UTF_8);
        httpExchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        httpExchange.sendResponseHeaders(n, byArray.length);
        try (OutputStream outputStream = httpExchange.getResponseBody();){
            outputStream.write(byArray);
        }
    }

    private static String escapeJson(String string) {
        if (string == null) {
            return "";
        }
        return string.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", "\\r").replace("\n", "\\n");
    }
}
