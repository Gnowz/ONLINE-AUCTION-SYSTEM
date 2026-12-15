package com.auction.server.network;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.RejectedExecutionException;

/** Server TCP nhận nhiều Client, mỗi kết nối được xử lý trên một luồng riêng. */
public class SocketServer implements AutoCloseable {
    private final int port;
    private final RequestHandler requestHandler;
    private final ClientManager clientManager = new ClientManager();
    private final ExecutorService clientThreads = new ThreadPoolExecutor(4, 32, 60L,
            TimeUnit.SECONDS, new ArrayBlockingQueue<>(128), new ThreadPoolExecutor.AbortPolicy());
    private ServerSocket serverSocket;
    private volatile boolean isRunning;

    public SocketServer(int port, RequestHandler requestHandler) {
        this.port = port;
        this.requestHandler = requestHandler;
    }

    /** Bắt đầu nhận kết nối. Phương thức này chạy cho đến khi gọi close(). */
    public void start() throws IOException {
        serverSocket = new ServerSocket(port);
        isRunning = true;
        System.out.println("Auction server is listening on port " + serverSocket.getLocalPort());

        try {
            while (isRunning) {
                Socket clientSocket = serverSocket.accept();
                ClientHandler clientHandler = new ClientHandler(
                        clientSocket, clientManager, requestHandler);
                try {
                    clientThreads.execute(clientHandler);
                    System.out.println("Client connected.");
                } catch (RejectedExecutionException overloaded) {
                    clientSocket.close();
                }
            }
        } catch (IOException exception) {
            if (isRunning) {
                throw exception;
            }
        } finally {
            close();
        }
    }

    public ClientManager getClientManager() {
        return clientManager;
    }

    @Override
    public void close() {
        isRunning = false;
        if (serverSocket != null && !serverSocket.isClosed()) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
                // Server socket đang được đóng.
            }
        }
        clientThreads.shutdownNow();
    }
}
