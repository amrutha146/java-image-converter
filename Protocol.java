// Reconstructed from the project's Protocol.class using CFR decompiler.
/** Shared constants for the binary ICP v1 protocol spoken over TCP. */
public final class Protocol {
    // Every request starts with this two-byte marker and a protocol version.
    public static final int MAGIC = 18765;
    public static final byte VERSION = 1;

    // Request command values tell the server which image operation to perform.
    public static final byte CMD_CONVERT = 1;
    public static final byte CMD_COMPRESS = 2;
    public static final byte CMD_COMPRESS_TARGET = 3;

    // Target format codes are compact values carried in the binary request.
    public static final byte FMT_JPG = 1;
    public static final byte FMT_PNG = 2;
    public static final byte FMT_BMP = 3;
    // Response status values: zero is success; nonzero values describe errors.
    public static final byte OK = 0;
    public static final byte ERR_FORMAT = 1;
    public static final byte ERR_IMAGE = 2;
    public static final byte ERR_TOO_LARGE = 3;
    public static final byte ERR_BAD_REQUEST = 4;
    // Shared limits/defaults keep the client and server in agreement.
    public static final int MAX_SIZE = 0xA00000;
    public static final int PORT = 5000;

    private Protocol() {
    }

    public static String formatName(byte by) {
        switch (by) {
            case 1: {
                return "jpg";
            }
            case 2: {
                return "png";
            }
            case 3: {
                return "bmp";
            }
        }
        return null;
    }
}
