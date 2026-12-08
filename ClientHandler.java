// Reconstructed from the project's ClientHandler.class using CFR decompiler.
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Reads ICP requests from one connected client socket and sends image results back.
 *
 * ImageServer creates one handler for each accepted connection and runs it on a
 * worker thread. The handler owns that connection: it reads framed requests,
 * validates fields before allocating the image buffer, calls ImageProcessor,
 * and writes either a success response or a protocol error. The client and
 * server use matching field order so each side can parse the TCP byte stream.
 */
public class ClientHandler
implements Runnable {
    private final Socket socket;

    public ClientHandler(Socket socket) {
        this.socket = socket;
    }

    @Override
    public void run() {
        String string = String.valueOf(this.socket.getRemoteSocketAddress());
        ClientHandler.log(string, "connected");
        // This handler owns the connected socket. Data streams make it convenient
        // to read/write the protocol's fixed-size numbers and byte payloads.
        try (Socket socket = this.socket;
             DataInputStream dataInputStream = new DataInputStream(new BufferedInputStream(this.socket.getInputStream()));
             DataOutputStream dataOutputStream = new DataOutputStream(new BufferedOutputStream(this.socket.getOutputStream()));){
            this.socket.setSoTimeout(30000);
            while (true) {
                int n;
                try {
                    // A connection may carry multiple framed requests. EOF means
                    // the client closed the connection cleanly.
                    n = dataInputStream.readUnsignedShort();
                }
                catch (EOFException eOFException) {
                    break;
                }
                if (n != 18765) {
                    ClientHandler.sendError(dataOutputStream, (byte)4, 0, "Bad magic number");
                    break;
                }
                byte by = dataInputStream.readByte();
                byte by2 = dataInputStream.readByte();
                byte by3 = dataInputStream.readByte();
                int n2 = dataInputStream.readUnsignedByte();
                int n3 = dataInputStream.readUnsignedShort();
                // The filename is variable length, so the two-byte length tells
                // the receiver exactly how many UTF-8 bytes belong to its name.
                byte[] byArray = new byte[n3];
                dataInputStream.readFully(byArray);
                String string2 = new String(byArray, StandardCharsets.UTF_8);
                int n4 = dataInputStream.readInt();
                // Validate version, command, and size before allocating memory
                // for the incoming image. This caps each payload at 10 MiB.
                if (by != 1 || by2 != 1 && by2 != 2 && by2 != 3) {
                    ClientHandler.sendError(dataOutputStream, (byte)4, 0, "Unsupported version/command");
                    break;
                }
                if (n4 <= 0 || n4 > 0xA00000) {
                    ClientHandler.sendError(dataOutputStream, (byte)3, 0, "Payload size must be 1..10485760");
                    break;
                }
                byte[] byArray2 = new byte[n4];
                // TCP is a byte stream; readFully ensures the complete declared
                // image payload is read even if it arrives in multiple packets.
                dataInputStream.readFully(byArray2);
                int n5 = by2 == 3 ? dataInputStream.readInt() : 0;
                String string3 = Protocol.formatName(by3);
                if (string3 == null) {
                    ClientHandler.sendError(dataOutputStream, (byte)1, n4, "Unsupported target format");
                    continue;
                }
                long l = System.currentTimeMillis();
                try {
                    // Select the operation requested by the client. The processor
                    // returns encoded bytes; it does not write them to disk.
                    byte[] byArray3 = by2 == 3 ? ImageProcessor.compressToSize(byArray2, string3, n5) : (by2 == 2 ? ImageProcessor.compress(byArray2, string3, n2) : ImageProcessor.convert(byArray2, string3, n2));
                    int n6 = (int)(System.currentTimeMillis() - l);
                    // Success response: status, input size, output size, elapsed
                    // processing time, followed by the output image bytes.
                    dataOutputStream.writeByte(0);
                    dataOutputStream.writeInt(n4);
                    dataOutputStream.writeInt(byArray3.length);
                    dataOutputStream.writeInt(n6);
                    dataOutputStream.write(byArray3);
                    dataOutputStream.flush();
                    ClientHandler.log(string, String.format("%s -> %s  %d B -> %d B (%.1f%%) in %d ms", string2, string3, n4, byArray3.length, 100.0 * (double)byArray3.length / (double)n4, n6));
                }
                catch (IOException iOException) {
                    ClientHandler.sendError(dataOutputStream, (byte)2, n4, iOException.getMessage());
                }
            }
        }
        catch (IOException iOException) {
            ClientHandler.log(string, "connection error: " + iOException.getMessage());
        }
        ClientHandler.log(string, "disconnected");
    }

    private static void sendError(DataOutputStream dataOutputStream, byte by, int n, String string) throws IOException {
        // Error replies use the same response header, followed by writeUTF text.
        dataOutputStream.writeByte(by);
        dataOutputStream.writeInt(n);
        dataOutputStream.writeInt(0);
        dataOutputStream.writeInt(0);
        dataOutputStream.writeUTF(string == null ? "error" : string);
        dataOutputStream.flush();
    }

    private static void log(String string, String string2) {
        System.out.println("[" + Thread.currentThread().getName() + "] " + string + " " + string2);
    }
}
