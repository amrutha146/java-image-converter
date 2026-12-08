// Reconstructed from the project's ImageServer.class using CFR decompiler.
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * TCP server that accepts ICP v1 clients and assigns each connection to a worker.
 *
 * The ServerSocket is the listening endpoint bound to the selected local port.
 * It is not used to exchange image bytes directly: accept() creates a separate
 * connected Socket for each client. ClientHandler performs the request/response
 * work on that connected socket while this main loop continues accepting clients.
 */
public class ImageServer {
    public static void main(String[] stringArray) throws IOException {
        // Allow an optional listening port; otherwise use the protocol default.
        int n = stringArray.length > 0 ? Integer.parseInt(stringArray[0]) : 5000;
        // A fixed pool bounds the number of client handlers running at once.
        ExecutorService executorService = Executors.newFixedThreadPool(10);
        try {
            // ServerSocket listens for incoming TCP connections. accept() blocks
            // until a client connects, then returns a Socket for that client only.
            ServerSocket serverSocket = new ServerSocket(n);
            try {
                System.out.println("Image server listening on port " + n);
                while (true) {
                    Socket socket = serverSocket.accept();
                    // Handle each connected client on a worker thread so the accept
                    // loop can immediately continue listening for other clients.
                    executorService.execute(new ClientHandler(socket));
                }
            }
            catch (Throwable throwable) {
                try {
                    serverSocket.close();
                }
                catch (Throwable throwable2) {
                    throwable.addSuppressed(throwable2);
                }
                throw throwable;
            }
        }
        catch (Throwable throwable) {
            executorService.shutdown();
            throw throwable;
        }
    }
}
