package me.ele.lancet.plugin.internal.context;

import java.io.File;
import java.util.Collections;
import java.util.Map;

import me.ele.lancet.weaver.internal.graph.Status;

public class DirectoryInput implements QualifiedContent {
    private final File file;
    private final String name;
    private final Map<File, Status> changedFiles;

    public DirectoryInput(File file, Map<File, Status> changedFiles) {
        this(file, file.getName(), changedFiles);
    }

    public DirectoryInput(File file, String name, Map<File, Status> changedFiles) {
        this.file = file;
        this.name = name;
        this.changedFiles = changedFiles == null ? Collections.emptyMap() : changedFiles;
    }

    @Override
    public File getFile() {
        return file;
    }

    @Override
    public String getName() {
        return name;
    }

    public Map<File, Status> getChangedFiles() {
        return Collections.unmodifiableMap(changedFiles);
    }

    @Override
    public Status getStatus() {
        return Status.ADDED;
    }
}
