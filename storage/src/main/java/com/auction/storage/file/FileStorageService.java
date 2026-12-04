package com.auction.storage.file;

import com.auction.common.exception.AuctionException;
import com.auction.common.exception.ErrorCode;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.Optional;

public class FileStorageService {
    private final Path baseDir;

    public FileStorageService(Path baseDir) {
        this.baseDir = Objects.requireNonNull(baseDir);
    }

    public <T extends Serializable> void save(String fileName, T data) {
        Path target = baseDir.resolve(fileName);
        Path temp = baseDir.resolve(fileName + ".tmp");
        try {
            Files.createDirectories(baseDir);
            try (ObjectOutputStream out = new ObjectOutputStream(
                    new BufferedOutputStream(Files.newOutputStream(temp)))) {
                out.writeObject(data);
            }
            moveReplacing(temp, target);
        } catch (IOException e) {
            throw new AuctionException(ErrorCode.INTERNAL_ERROR,
                    "Không thể lưu dữ liệu vào file " + fileName, e);
        }
    }

    @SuppressWarnings("unchecked")
    public <T extends Serializable> Optional<T> load(String fileName) {
        Path target = baseDir.resolve(fileName);
        if (!Files.exists(target)) {
            return Optional.empty();
        }
        try (ObjectInputStream in = new ObjectInputStream(
                new BufferedInputStream(Files.newInputStream(target)))) {
            return Optional.of((T) in.readObject());
        } catch (IOException | ClassNotFoundException e) {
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