package com.storage.service;

import com.storage.config.StorageProperties;
import com.storage.exception.FileNotFoundException;
import com.storage.exception.InvalidPathException;
import com.storage.exception.StorageException;
import com.storage.model.DirectoryListing;
import com.storage.model.FileInfo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class FileStorageService {

    private final StorageProperties storageProperties;

    public boolean save(String path, InputStream data) {
        Path target = toAbsolutePath(path);

        if (Files.isDirectory(target)) {
            throw new InvalidPathException("Cannot overwrite a directory: %s".formatted(path));
        }

        boolean isNew = !Files.exists(target);

        try {
            Files.createDirectories(target.getParent());
            Files.copy(data, target, StandardCopyOption.REPLACE_EXISTING);
            log.info("{} file at {}", isNew ? "Created" : "Overwritten", path);
            return isNew;
        } catch (IOException e) {
            throw new StorageException("Failed to save file: %s".formatted(path), e);
        }
    }

    public boolean copy(String sourcePath, String destinationPath) {
        Path src = toAbsolutePath(sourcePath);
        Path dst = toAbsolutePath(destinationPath);

        if (!Files.exists(src)) {
            throw new FileNotFoundException(sourcePath);
        }
        if (Files.isDirectory(src)) {
            throw new InvalidPathException("Source is a directory; only files can be copied");
        }

        boolean isNew = !Files.exists(dst);

        try {
            Files.createDirectories(dst.getParent());
            Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
            log.info("Copied {} -> {} ({})", sourcePath, destinationPath, isNew ? "created" : "overwritten");
            return isNew;
        } catch (IOException e) {
            throw new StorageException(
                    "Failed to copy from " + sourcePath + " to " + destinationPath, e);
        }
    }

    public Resource loadAsResource(String logicalPath) {
        Path file = toAbsolutePath(logicalPath);

        if (!Files.exists(file)) {
            throw new FileNotFoundException(logicalPath);
        }
        if (Files.isDirectory(file)) {
            throw new InvalidPathException("Path is a directory, not a file: %s".formatted(logicalPath));
        }

        try {
            Resource resource = new UrlResource(file.toUri());
            if (!resource.isReadable()) {
                throw new StorageException("File is not readable: %s".formatted(logicalPath));
            }
            return resource;
        } catch (MalformedURLException e) {
            throw new StorageException("Malformed path: %s".formatted(logicalPath), e);
        }
    }

    public DirectoryListing listDirectory(String logicalPath) {
        Path dir = toAbsolutePath(logicalPath);

        if (!Files.exists(dir)) {
            throw new FileNotFoundException(logicalPath);
        }
        if (!Files.isDirectory(dir)) {
            throw new InvalidPathException("Path is a file, not a directory: " + logicalPath);
        }

        try (Stream<Path> entries = Files.list(dir)) {
            List<FileInfo> infos = entries
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .map(this::toFileInfo)
                    .toList();

            return DirectoryListing.builder()
                    .path(logicalPath.isEmpty() ? "/" : logicalPath)
                    .totalEntries(infos.size())
                    .entries(infos)
                    .build();
        } catch (IOException e) {
            throw new StorageException("Failed to list directory: " + logicalPath, e);
        }
    }

    public FileInfo getFileInfo(String logicalPath) {
        Path file = toAbsolutePath(logicalPath);
        if (!Files.exists(file)) {
            throw new FileNotFoundException(logicalPath);
        }
        return toFileInfo(file);
    }

    public void delete(String logicalPath) {
        Path target = toAbsolutePath(logicalPath);

        if (!Files.exists(target)) {
            throw new FileNotFoundException(logicalPath);
        }

        try {
            if (Files.isDirectory(target)) {
                deleteRecursively(target);
                log.info("Deleted directory (recursive): {}", logicalPath);
            } else {
                Files.delete(target);
                log.info("Deleted file: {}", logicalPath);
            }
        } catch (IOException e) {
            throw new StorageException("Failed to delete: %s".formatted(logicalPath), e);
        }
    }

    public boolean isDirectory(String logicalPath) {
        return Files.isDirectory(toAbsolutePath(logicalPath));
    }

    private Path toAbsolutePath(String logicalPath) {
        Path root = storageProperties.getRootDirectory();
        Path absolutePath = Path.of(root.toString(), logicalPath);
        if (!absolutePath.startsWith(root) || logicalPath.contains("..")) {
            throw new InvalidPathException("Path traversal isn't allowed");
        }
        return absolutePath;
    }

    private void deleteRecursively(Path directory) throws IOException {
        try (Stream<Path> walk = Files.walk(directory)) {
            walk.sorted(Comparator.reverseOrder())
                    .forEach(path -> {
                        try {
                            Files.delete(path);
                        } catch (IOException e) {
                            throw new StorageException("Failed to delete: %s".formatted(path), e);
                        }
                    });
        }
    }

    private FileInfo toFileInfo(Path path) {
        try {
            BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class);
            boolean isDir = attrs.isDirectory();

            return FileInfo.builder()
                    .name(path.getFileName().toString())
                    .path(toLogicalPath(path))
                    .type(isDir ? FileInfo.FileType.DIRECTORY : FileInfo.FileType.FILE)
                    .sizeBytes(isDir ? null : attrs.size())
                    .lastModified(attrs.lastModifiedTime().toInstant())
                    .mimeType(isDir ? null : probeMimeType(path))
                    .build();
        } catch (IOException e) {
            throw new StorageException("Failed to read file attributes: %s".formatted(path), e);
        }
    }

    private String toLogicalPath(Path absolutePath) {
        Path root = storageProperties.getRootDirectory();
        return "/" + root.relativize(absolutePath).toString().replace("\\", "/");
    }

    private String probeMimeType(Path path) {
        try {
            String detected = Files.probeContentType(path);
            return detected != null ? detected : "application/octet-stream";
        } catch (IOException e) {
            return "application/octet-stream";
        }
    }
}
