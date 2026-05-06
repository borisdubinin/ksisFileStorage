package com.storage.model;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class DirectoryListing {

    private final String path;
    private final int totalEntries;
    private final List<FileInfo> entries;
}
