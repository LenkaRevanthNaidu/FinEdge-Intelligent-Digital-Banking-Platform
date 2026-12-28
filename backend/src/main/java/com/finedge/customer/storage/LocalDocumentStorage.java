package com.finedge.customer.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class LocalDocumentStorage implements DocumentStorage {

    private final Path folder;

    /** Takes a String, because Spring would look for a relative Path inside the web application first. */
    LocalDocumentStorage(@Value("${finedge.kyc.storage-dir}") String folder) {
        this.folder = Path.of(folder).toAbsolutePath().normalize();
    }

    @Override
    public void save(String key, byte[] content) {
        try {
            Files.createDirectories(folder);
            Files.write(resolve(key), content, StandardOpenOption.CREATE_NEW);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not store document", ex);
        }
    }

    @Override
    public byte[] read(String key) {
        try {
            return Files.readAllBytes(resolve(key));
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read document", ex);
        }
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not delete document", ex);
        }
    }

    /** Keys are made by us, but a check here means a "../" can never reach outside the folder. */
    private Path resolve(String key) {
        Path file = folder.resolve(key).normalize();
        if (!folder.equals(file.getParent())) {
            throw new IllegalArgumentException("Invalid storage key");
        }
        return file;
    }
}
