package com.storage.exception;

public class FileNotFoundException extends StorageException {
    public FileNotFoundException(String path) {
        super("File or directory not found: " + path);
    }
}
