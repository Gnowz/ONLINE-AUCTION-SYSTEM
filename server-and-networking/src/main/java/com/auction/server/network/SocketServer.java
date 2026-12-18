package com.auction.server.network;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** TCP server. Lifecycle transitions are serialized so close cannot race startup. */
public class SocketServer implements AutoCloseable {
    private static final int MAX_CONCURRENT_CLIENTS = 256;
    private static final boolean IS_WINDOWS =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

    private final int port;
    private final RequestHandler requestHandler;
    private final ClientManager clientManager = new ClientManager();
    private final AtomicInteger workerSeq = new AtomicInteger();
    private final ExecutorService clientThreads = new ThreadPoolExecutor(
            4, MAX_CONCURRENT_CLIENTS, 60L, TimeUnit.SECONDS,
            new SynchronousQueue<>(),
            runnable -> {
                Thread thread = new Thread(runnable, "auction-client-worker-" + workerSeq.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.AbortPolicy());
    private final Object lifecycleLock = new Object();
    private final CompletableFuture<Integer> startup = new CompletableFuture<>();
    private ServerSocket serverSocket;
    private volatile boolean running;
    private volatile boolean closed;
    private volatile int boundPort = -1;
    private boolean startInvoked;
    private Thread acceptThread;

    public SocketServer(int port, RequestHandler requestHandler) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Port must be between 0 and 65535.");
        }
        this.port = port;
        this.requestHandler = requestHandler;
    }

    /** Blocking accept loop. Call from a dedicated thread for GUI applications. */
    public void start() throws IOException {
        final ServerSocket listeningSocket;
        synchronized (lifecycleLock) {
            if (closed) {
                throw new IOException("Server has already been closed.");
            }
            if (startInvoked) {
                throw new IOException("Server can only be started once.");
            }
            startInvoked = true;
            if (acceptThread == null) {
                acceptThread = Thread.currentThread();
            }
            listeningSocket = new ServerSocket();
            serverSocket = listeningSocket;
            try {
                // On Windows, false enforces exclusive port ownership; on POSIX, true allows immediate rebind after close.
                listeningSocket.setReuseAddress(!IS_WINDOWS);
                listeningSocket.bind(new InetSocketAddress(port));
                boundPort = listeningSocket.getLocalPort();
                running = true;
                if (requestHandler != null) {
                    requestHandler.onServerStarted(clientManager);
                }
                startup.complete(boundPort);
            } catch (IOException | RuntimeException failure) {
                closed = true;
                try {
                    listeningSocket.close();
                } catch (IOException closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
                startup.completeExceptionally(failure);
                clientThreads.shutdownNow();
                throw failure;
            }
        }

        System.out.println("Auction server is listening on port " + boundPort);
        try {
            while (running) {
                Socket clientSocket = listeningSocket.accept();
                if (!running || closed) {
                    clientSocket.close();
                    break;
                }
                try {
                    clientSocket.setTcpNoDelay(true);
                    clientSocket.setKeepAlive(true);
                    clientThreads.execute(new ClientHandler(clientSocket, clientManager, requestHandler));
                } catch (RejectedExecutionException | IOException overloaded) {
                    clientSocket.close();
                }
            }
        } catch (IOException exception) {
            if (running && !closed) {
                throw exception;
            }
        } finally {
            close();
        }
    }

    /** Starts the server on a daemon thread and completes after bind succeeds. */
    public CompletableFuture<Integer> startAsync() {
        synchronized (lifecycleLock) {
            if (acceptThread != null) {
                return startup;
            }
            if (closed) {
                startup.completeExceptionally(new IOException("Server has already been closed."));
                return startup;
            }
            acceptThread = new Thread(() -> {
                try {
                    start();
                } catch (IOException failure) {
                    startup.completeExceptionally(failure);
                }
            }, "auction-server-accept");
            acceptThread.setDaemon(true);
            acceptThread.start();
            return startup;
        }
    }

    public int getLocalPort() {
        return boundPort;
    }

    public ClientManager getClientManager() {
        return clientManager;
    }

    public boolean isRunning() {
        return running && !closed;
    }

    @Override
    public void close() {
        ServerSocket socketToClose;
        Thread threadToJoin;
        synchronized (lifecycleLock) {
            if (closed) {
                return;
            }
            closed = true;
            running = false;
            socketToClose = serverSocket;
            threadToJoin = acceptThread;
            if (!startup.isDone()) {
                startup.completeExceptionally(new IOException("Server closed before startup completed."));
            }
        }
        if (socketToClose != null) {
            try {
                socketToClose.close();
            } catch (IOException ignored) {
            }
        }
        if (threadToJoin != null && threadToJoin != Thread.currentThread()) {
            try {
                threadToJoin.join(1_000);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        clientManager.closeAll();
        if (requestHandler instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (Exception failure) {
                System.err.println("Request handler shutdown failed: " + failure.getMessage());
            }
        }
        clientThreads.shutdownNow();
        try {
            if (!clientThreads.awaitTermination(2, TimeUnit.SECONDS)) {
                System.err.println("Some client workers did not terminate within 2 seconds.");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
