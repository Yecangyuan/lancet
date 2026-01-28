package me.ele.lancet.plugin.internal.context;

import java.io.File;

import me.ele.lancet.weaver.internal.graph.Status;

public interface QualifiedContent {
    File getFile();

    String getName();

    Status getStatus();
}
