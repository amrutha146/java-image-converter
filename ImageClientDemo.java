import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Command-line TCP client for demonstrating the ICP v1 socket protocol.
 * This class reads an image from disk, asks ImageClient to send it to the
 * image server, and saves the bytes returned by the server.
 */
public final class ImageClientDemo {
    private ImageClientDemo() {}

    public static void main(String[] args) {
        // Expect: host, port, operation, input, output format, quality/target size,
        // and optionally an output filename.
        if (args.length < 6 || args.length > 7) {
            printUsage();
            System.exit(1);
        }

        // Parse and validate the connection details and request options.
        String host = args[0];
        int port;
        try {
            port = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            System.err.println("Port must be a number.");
            System.exit(1);
            return;
        }

        String mode = args[2].toLowerCase();
        Path input = Path.of(args[3]);
        Byte format = parseFormat(args[4]);
        int value;
        try {
            value = Integer.parseInt(args[5]);
        } catch (NumberFormatException e) {
            System.err.println("Quality or target KB must be a number.");
            System.exit(1);
            return;
        }

        if (format == null || !Files.isRegularFile(input)) {
            System.err.println(format == null ? "Format must be JPG, PNG, or BMP." : "Input file not found.");
            System.exit(1);
        }

        // Choose a default output name beside the input when none was supplied.
        String extension = Protocol.formatName(format);
        Path output = args.length == 7
                ? Path.of(args[6])
                : input.resolveSibling(stripExtension(input.getFileName().toString()) + "_output." + extension);

        try {
            // Load the image bytes, then use the reusable TCP client. try-with-resources
            // closes the socket even if sending or receiving the request fails.
            byte[] data = Files.readAllBytes(input);
            ImageClient.Result result;
            try (ImageClient client = new ImageClient(host, port)) {
                // Each method writes the matching ICP command and reads the server reply.
                switch (mode) {
                    case "convert":
                        result = client.convert(input.getFileName().toString(), data, format, value);
                        break;
                    case "compress":
                        result = client.compress(input.getFileName().toString(), data, format, value);
                        break;
                    case "target":
                        result = client.compressToSize(input.getFileName().toString(), data, format, value * 1024);
                        break;
                    default:
                        System.err.println("Mode must be convert, compress, or target.");
                        return;
                }
            }

            if (result.status != Protocol.OK) {
                System.err.println("Server error: " + result.error);
                System.exit(2);
            }
            // A successful response contains the converted/compressed image bytes.
            Files.write(output, result.data);
            System.out.printf("Saved %s (%d B -> %d B, server: %d ms, RTT: %d ms)%n",
                    output, result.originalSize, result.newSize, result.timeMs, result.rttMs);
        } catch (IOException e) {
            System.err.println("Client error: " + e.getMessage());
            System.exit(2);
        }
    }

    private static Byte parseFormat(String raw) {
        // Map user-friendly format names to the numeric codes used by ICP v1.
        switch (raw.toUpperCase()) {
            case "JPG":
            case "JPEG": return Protocol.FMT_JPG;
            case "PNG": return Protocol.FMT_PNG;
            case "BMP": return Protocol.FMT_BMP;
            default: return null;
        }
    }

    private static String stripExtension(String filename) {
        // Remove the final extension so the default output name is not doubled.
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }

    private static void printUsage() {
        // Show the command syntax when arguments are missing or invalid.
        System.err.println("Usage: java ImageClientDemo <host> <port> <convert|compress|target>"
                + " <input> <JPG|PNG|BMP> <quality|targetKb> [output]");
    }
}
