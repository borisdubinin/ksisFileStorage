package com.storage.config;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Slf4j
@Getter
@Setter
@ConfigurationProperties(prefix = "storage")
public class StorageProperties {

    private String rootPath;
    private long maxFileSize;

    @PostConstruct
    public void init() throws IOException {
        Path root = Paths.get(rootPath);
        if (!Files.exists(root)) {
            Files.createDirectories(root);
            log.info("Created storage root directory: {}", root.toAbsolutePath());
        } else {
            log.info("Using existing storage root directory: {}", root.toAbsolutePath());
        }
    }

    public Path getRootDirectory() {
        return Paths.get(rootPath).toAbsolutePath();
    }
}
