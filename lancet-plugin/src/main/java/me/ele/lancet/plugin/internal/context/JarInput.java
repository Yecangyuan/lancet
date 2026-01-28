package me.ele.lancet.plugin.internal.context;

import java.io.File;

import me.ele.lancet.weaver.internal.graph.Status;

public class JarInput implements QualifiedContent {
    private final File file;
    private final String name;
    private final Status status;

    public JarInput(File file, Status status) {
        this(file, status, file.getName());
    }

    public JarInput(File file, Status status, String name) {
        this.file = file;
        this.status = status;
        this.name = name;
    }

    @Override
    public File getFile() {
        return file;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Status getStatus() {
        return status;
    }
}
