// Reconstructed from the project's ImageClient.class using CFR decompiler.
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** TCP client that sends ICP v1 requests to ImageServer and reads its replies. */
public class ImageClient
implements AutoCloseable {
    private final Socket socket;
    private final DataInputStream in;
    private final DataOutputStream out;

    public ImageClient(String string, int n) throws IOException {
        // Socket(host, port) initiates a TCP connection to the image server.
        this.socket = new Socket(string, n);
        // Bound how long a read waits if the server stops responding.
        this.socket.setSoTimeout(30000);
        // Buffer streams and use data streams for the protocol's binary fields.
        this.in = new DataInputStream(new BufferedInputStream(this.socket.getInputStream()));
        this.out = new DataOutputStream(new BufferedOutputStream(this.socket.getOutputStream()));
    }

    public Result convert(File file, byte by, int n) throws IOException {
        return this.convert(file.getName(), Files.readAllBytes(file.toPath()), by, n);
    }

    public Result compress(String string, byte[] byArray, byte by, int n) throws IOException {
        return this.send((byte)2, string, byArray, by, n, 0);
    }

    public Result compressToSize(String string, byte[] byArray, byte by, int n) throws IOException {
        return this.send((byte)3, string, byArray, by, 75, n);
    }

    public Result convert(String string, byte[] byArray, byte by, int n) throws IOException {
        return this.send((byte)1, string, byArray, by, n, 0);
    }

    private Result send(byte by, String string, byte[] byArray, byte by2, int n, int n2) throws IOException {
        // ICP v1 frames each request with a header, filename length, and image length.
        byte[] byArray2 = string.getBytes(StandardCharsets.UTF_8);
        int n3 = 12 + byArray2.length + byArray.length + (by == 3 ? 4 : 0);
        long l = System.nanoTime();
        this.out.writeShort(18765);
        this.out.writeByte(1);
        this.out.writeByte(by);
        this.out.writeByte(by2);
        this.out.writeByte(n);
        this.out.writeShort(byArray2.length);
        this.out.write(byArray2);
        this.out.writeInt(byArray.length);
        this.out.write(byArray);
        if (by == 3) {
            this.out.writeInt(n2);
        }
        this.out.flush();
        // Read the fixed response header, then read exactly the returned image
        // length (or a UTF error message) from the TCP input stream.
        byte by3 = this.in.readByte();
        int n4 = this.in.readInt();
        int n5 = this.in.readInt();
        int n6 = this.in.readInt();
        if (by3 == 0) {
            byte[] byArray3 = new byte[n5];
            this.in.readFully(byArray3);
            int n7 = (int)((System.nanoTime() - l) / 1000000L);
            return new Result(by3, by, n4, n5, n6, n7, n3, byArray3, null);
        }
        int n8 = (int)((System.nanoTime() - l) / 1000000L);
        return new Result(by3, by, n4, n5, n6, n8, n3, null, this.in.readUTF());
    }

    @Override
    public void close() throws IOException {
        // Closing the socket also closes its input and output streams.
        this.socket.close();
    }

    public static class Result {
        public final byte status;
        public final byte cmd;
        public final int originalSize;
        public final int newSize;
        public final int timeMs;
        public final int rttMs;
        public final int requestBytes;
        public final byte[] data;
        public final String error;

        Result(byte by, byte by2, int n, int n2, int n3, int n4, int n5, byte[] byArray, String string) {
            this.status = by;
            this.cmd = by2;
            this.originalSize = n;
            this.newSize = n2;
            this.timeMs = n3;
            this.rttMs = n4;
            this.requestBytes = n5;
            this.data = byArray;
            this.error = string;
        }
    }
}
