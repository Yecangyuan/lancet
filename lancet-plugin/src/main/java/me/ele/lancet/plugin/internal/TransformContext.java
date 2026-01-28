package me.ele.lancet.plugin.internal;

import com.google.common.hash.Hashing;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import me.ele.lancet.plugin.internal.context.DirectoryInput;
import me.ele.lancet.plugin.internal.context.JarInput;
import me.ele.lancet.plugin.internal.context.QualifiedContent;
import me.ele.lancet.weaver.internal.graph.Graph;
import me.ele.lancet.weaver.internal.graph.Status;

/**
 * A data sets collect all jar info and pre-analysis result.
 */
public class TransformContext {

    private final boolean incremental;

    private final Collection<JarInput> allJars;
    private final Collection<JarInput> addedJars;
    private final Collection<JarInput> removedJars;
    private final Collection<JarInput> changedJars;
    private final Collection<DirectoryInput> allDirs;

    private final GlobalContext global;
    private final File outputJarsDir;
    private final File outputDirsDir;
    private final Map<QualifiedContent, File> outputCache = new HashMap<>();

    private List<String> hookClasses;
    private Graph graph;

    public TransformContext(GlobalContext global,
                            Collection<JarInput> jars,
                            Collection<DirectoryInput> dirs,
                            File outputJarsDir,
                            File outputDirsDir,
                            boolean incremental) {
        this.global = global;
        this.outputJarsDir = outputJarsDir;
        this.outputDirsDir = outputDirsDir;
        this.incremental = incremental;

        this.allJars = new ArrayList<>(jars.size());
        this.addedJars = new ArrayList<>(jars.size());
        this.changedJars = new ArrayList<>(jars.size());
        this.removedJars = new ArrayList<>(jars.size());
        this.allDirs = new ArrayList<>(dirs.size());

        init(jars, dirs);
    }

    private void init(Collection<JarInput> jars, Collection<DirectoryInput> dirs) {
        allJars.addAll(jars);
        allDirs.addAll(dirs);

        if (!incremental) {
            return;
        }

        for (JarInput jarInput : jars) {
            switch (jarInput.getStatus()) {
                case ADDED:
                    addedJars.add(jarInput);
                    break;
                case REMOVED:
                    removedJars.add(jarInput);
                    break;
                case CHANGED:
                    changedJars.add(jarInput);
                    break;
                default:
                    break;
            }
        }
    }

    public boolean isIncremental() {
        return incremental;
    }

    public Collection<JarInput> getAllJars() {
        return Collections.unmodifiableCollection(allJars);
    }

    public Collection<DirectoryInput> getAllDirs() {
        return Collections.unmodifiableCollection(allDirs);
    }

    public Collection<JarInput> getAddedJars() {
        return Collections.unmodifiableCollection(addedJars);
    }

    public Collection<JarInput> getChangedJars() {
        return Collections.unmodifiableCollection(changedJars);
    }

    public Collection<JarInput> getRemovedJars() {
        return Collections.unmodifiableCollection(removedJars);
    }

    public File getRelativeFile(QualifiedContent content) {
        return outputCache.computeIfAbsent(content, this::createOutputLocation);
    }

    private File createOutputLocation(QualifiedContent content) {
        String uniqueName = uniqueName(content);
        if (content instanceof JarInput) {
            return new File(outputJarsDir, uniqueName + ".jar");
        }
        return new File(outputDirsDir, uniqueName);
    }

    private String uniqueName(QualifiedContent content) {
        String baseName = content.getName();
        if (baseName.endsWith(".jar")) {
            baseName = baseName.substring(0, baseName.length() - 4);
        }
        baseName = baseName.replaceAll("[^A-Za-z0-9_.-]", "_");
        String hash = Hashing.sha1().hashString(content.getFile().getAbsolutePath(), StandardCharsets.UTF_8).toString();
        return baseName + "_" + hash;
    }

    public void clear() throws IOException {
        deleteDir(outputJarsDir);
        deleteDir(outputDirsDir);
    }

    private void deleteDir(File dir) throws IOException {
        if (!dir.exists()) {
            return;
        }
        java.nio.file.Path path = dir.toPath();
        if (!Files.exists(path)) {
            return;
        }
        Files.walk(path)
                .sorted(Comparator.reverseOrder())
                .forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                });
    }

    public GlobalContext getGlobal() {
        return global;
    }

    public void setHookClasses(List<String> hookClasses) {
        this.hookClasses = hookClasses;
    }

    public List<String> getHookClasses() {
        return hookClasses;
    }

    public Graph getGraph() {
        return graph;
    }

    public void setGraph(Graph graph) {
        this.graph = graph;
    }

    @Override
    public String toString() {
        return "TransformContext{" +
                "allJars=" + allJars +
                ", addedJars=" + addedJars +
                ", removedJars=" + removedJars +
                ", changedJars=" + changedJars +
                ", allDirs=" + allDirs +
                '}';
    }
}
