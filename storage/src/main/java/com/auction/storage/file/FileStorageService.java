package com.auction.storage.file;

import com.auction.common.exception.AuctionException;
import com.auction.common.exception.ErrorCode;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Crash-safe binary file persistence service with fsync, atomic replacement, and automatic
 * {@code .bak} fallback recovery if a primary data file is corrupted by an abrupt OS crash.
 */
public class FileStorageService {
    private final Path baseDir;

    public FileStorageService(Path baseDir) {
        this.baseDir = Objects.requireNonNull(baseDir);
    }

    public Path getBaseDir() {
        return baseDir;
    }

    public synchronized <T extends Serializable> void save(String fileName, T data) {
        Path target = baseDir.resolve(fileName);
        Path backup = baseDir.resolve(fileName + ".bak");
        Path temp = baseDir.resolve(fileName + "." + UUID.randomUUID() + ".tmp");
        try {
            Files.createDirectories(baseDir);
            try (FileChannel channel = FileChannel.open(temp,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                 ObjectOutputStream out = new ObjectOutputStream(
                         new BufferedOutputStream(Channels.newOutputStream(channel)))) {
                out.writeObject(data);
                out.flush();
                channel.force(true);
            }
            if (Files.exists(target) && Files.size(target) > 0) {
                try {
                    Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) {
                    // Continue atomic replace even if backup copy cannot be refreshed.
                }
            }
            moveReplacing(temp, target);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
            }
            throw new AuctionException(ErrorCode.INTERNAL_ERROR,
                    "Không thể lưu dữ liệu vào file " + fileName, e);
        }
    }

    public synchronized <T extends Serializable> Optional<T> load(String fileName) {
        Path target = baseDir.resolve(fileName);
        Path backup = baseDir.resolve(fileName + ".bak");
        if (!Files.exists(target)) {
            if (Files.exists(backup)) {
                return readObjectFile(backup, fileName);
            }
            return Optional.empty();
        }
        try {
            return readObjectFile(target, fileName);
        } catch (AuctionException primaryFailure) {
            if (Files.exists(backup)) {
                Optional<T> recovered = readObjectFile(backup, fileName);
                try {
                    Files.copy(backup, target, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) {
                }
                return recovered;
            }
            throw primaryFailure;
        }
    }

    @SuppressWarnings("unchecked")
    private <T extends Serializable> Optional<T> readObjectFile(Path path, String fileName) {
        try (ObjectInputStream in = new ObjectInputStream(
                new BufferedInputStream(Files.newInputStream(path)))) {
            return Optional.of((T) in.readObject());
        } catch (IOException | ClassNotFoundException | RuntimeException e) {
            throw new AuctionException(ErrorCode.INTERNAL_ERROR,
                    "File dữ liệu bị hỏng hoặc không đọc được: " + fileName, e);
        }
    }

    private void moveReplacing(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
