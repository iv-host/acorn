package com.acorn.allowance.storage;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.function.Function;

import com.acorn.allowance.domain.LedgerDocument;
import com.acorn.allowance.domain.LedgerUpdate;
import com.acorn.allowance.error.StorageException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

public class FileBackedLedgerStore {
    private final Path file;
    private final ObjectMapper objectMapper;

    public FileBackedLedgerStore(Path file) {
        this.file = file.toAbsolutePath().normalize();
        this.objectMapper = JsonMapper.builder()
                .addModule(new JavaTimeModule())
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();
    }

    public synchronized LedgerDocument read() {
        return readSafely();
    }

    public synchronized <T> T update(Function<LedgerDocument, LedgerUpdate<T>> operation) {
        LedgerDocument current = readSafely();
        LedgerUpdate<T> update = operation.apply(current);
        if (update.document().version() != 1) {
            throw new StorageException("The allowance ledger has an unsupported version.", null);
        }
        try {
            writeDocument(update.document());
            return update.result();
        } catch (IOException exception) {
            throw new StorageException("The allowance ledger could not be updated.", exception);
        }
    }

    private LedgerDocument readSafely() {
        try {
            return readDocument();
        } catch (IOException | RuntimeException exception) {
            if (exception instanceof StorageException storageException) {
                throw storageException;
            }
            throw new StorageException("The allowance ledger is unavailable.", exception);
        }
    }

    private LedgerDocument readDocument() throws IOException {
        if (!Files.exists(file)) {
            LedgerDocument empty = LedgerDocument.empty();
            writeDocument(empty);
            return empty;
        }
        if (!Files.isRegularFile(file)) {
            throw new IOException("Configured ledger path is not a regular file.");
        }

        try {
            LedgerDocument document = objectMapper.readValue(file.toFile(), LedgerDocument.class);
            if (document.version() != 1) {
                throw new IOException("Unsupported ledger version.");
            }
            return document;
        } catch (JsonProcessingException exception) {
            throw new IOException("Ledger file is malformed.", exception);
        }
    }

    private void writeDocument(LedgerDocument document) throws IOException {
        Path parent = file.getParent();
        if (parent == null) {
            throw new IOException("Configured ledger path has no parent directory.");
        }
        Files.createDirectories(parent);
        byte[] bytes = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(document);
        Path temporary = createPrivateTemporaryFile(parent);
        try {
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                channel.force(true);
            }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            throw new IOException("The filesystem does not support atomic ledger replacement.", exception);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private Path createPrivateTemporaryFile(Path parent) throws IOException {
        try {
            return Files.createTempFile(
                    parent,
                    file.getFileName().toString(),
                    ".tmp",
                    PosixFilePermissions.asFileAttribute(EnumSet.of(
                            PosixFilePermission.OWNER_READ,
                            PosixFilePermission.OWNER_WRITE)));
        } catch (UnsupportedOperationException exception) {
            return Files.createTempFile(parent, file.getFileName().toString(), ".tmp");
        }
    }
}
