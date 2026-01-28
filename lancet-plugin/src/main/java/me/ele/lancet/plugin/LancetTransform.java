package me.ele.lancet.plugin;

import com.google.common.base.Joiner;
import com.google.common.base.Strings;
import com.google.common.io.Files;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.Directory;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFile;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.LocalState;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.file.FileCollection;
import org.gradle.work.ChangeType;
import org.gradle.work.FileChange;
import org.gradle.work.Incremental;
import org.gradle.work.InputChanges;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import me.ele.lancet.plugin.internal.GlobalContext;
import me.ele.lancet.plugin.internal.LocalCache;
import me.ele.lancet.plugin.internal.TransformContext;
import me.ele.lancet.plugin.internal.TransformProcessor;
import me.ele.lancet.plugin.internal.context.ContextReader;
import me.ele.lancet.plugin.internal.context.DirectoryInput;
import me.ele.lancet.plugin.internal.context.JarInput;
import me.ele.lancet.plugin.internal.context.QualifiedContent;
import me.ele.lancet.plugin.internal.preprocess.PreClassAnalysis;
import me.ele.lancet.weaver.MetaParser;
import me.ele.lancet.weaver.Weaver;
import me.ele.lancet.weaver.internal.AsmWeaver;
import me.ele.lancet.weaver.internal.entity.TransformInfo;
import me.ele.lancet.weaver.internal.graph.Status;
import me.ele.lancet.weaver.internal.log.Impl.FileLoggerImpl;
import me.ele.lancet.weaver.internal.log.Log;
import me.ele.lancet.weaver.internal.parser.AsmMetaParser;

public abstract class LancetTransform extends DefaultTask {

    @Incremental
    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ListProperty<RegularFile> getAllJars();

    @Incremental
    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ListProperty<Directory> getAllDirectories();

    @OutputFile
    public abstract RegularFileProperty getOutputJar();

    @LocalState
    public abstract DirectoryProperty getLancetDir();

    @Input
    public abstract Property<Boolean> getIncremental();

    @Input
    public abstract Property<String> getLogLevel();

    @Input
    public abstract Property<String> getLogFileName();

    @TaskAction
    public void transform(InputChanges inputChanges) throws IOException, InterruptedException {
        boolean incrementalRequested = getIncremental().getOrElse(true);
        boolean incremental = incrementalRequested && inputChanges.isIncremental();

        List<File> jarFiles = getAllJars().get().stream()
                .map(RegularFile::getAsFile)
                .collect(Collectors.toList());
        List<File> dirFiles = getAllDirectories().get().stream()
                .map(Directory::getAsFile)
                .collect(Collectors.toList());

        Map<File, Status> jarStatuses = new HashMap<>();
        Map<File, Map<File, Status>> dirChanges = new HashMap<>();
        boolean jarChanged = false;

        if (incremental) {
            FileCollection jarInputs = getProject().files(getAllJars());
            FileCollection dirInputs = getProject().files(getAllDirectories());

            for (FileChange change : inputChanges.getFileChanges(jarInputs)) {
                Status status = toStatus(change);
                jarStatuses.put(change.getFile(), status);
                if (status != Status.NOTCHANGED) {
                    jarChanged = true;
                }
            }

            for (FileChange change : inputChanges.getFileChanges(dirInputs)) {
                File root = findRoot(change.getFile(), dirFiles);
                if (root == null) {
                    continue;
                }
                dirChanges.computeIfAbsent(root, ignored -> new HashMap<>())
                        .put(change.getFile(), toStatus(change));
            }
        }

        if (jarChanged) {
            incremental = false;
        }

        List<JarInput> jarInputs = new ArrayList<>(jarFiles.size());
        List<DirectoryInput> dirInputs = new ArrayList<>(dirFiles.size());

        for (File jarFile : jarFiles) {
            Status status = incremental
                    ? jarStatuses.getOrDefault(jarFile, Status.NOTCHANGED)
                    : Status.ADDED;
            jarInputs.add(new JarInput(jarFile, status));
        }

        for (File dirFile : dirFiles) {
            Map<File, Status> changes = incremental
                    ? dirChanges.getOrDefault(dirFile, Collections.emptyMap())
                    : Collections.emptyMap();
            dirInputs.add(new DirectoryInput(dirFile, changes));
        }

        GlobalContext global = new GlobalContext(getProject(), getLancetDir().get().getAsFile());
        File tempRoot = new File(getTemporaryDir(), "lancet");
        File outputJarsDir = new File(tempRoot, "jars");
        File outputDirsDir = new File(tempRoot, "dirs");

        TransformContext context = new TransformContext(
                global,
                jarInputs,
                dirInputs,
                outputJarsDir,
                outputDirsDir,
                incremental
        );

        initLog(global);

        Log.i("start time: " + System.currentTimeMillis());

        // collect the information this compile need
        Log.i("after android plugin, incremental: " + context.isIncremental());
        Log.i("now: " + System.currentTimeMillis());

        boolean useIncremental = getIncremental().getOrElse(true);

        LocalCache cache = new LocalCache(global.getLancetDir());
        PreClassAnalysis preClassAnalysis = new PreClassAnalysis(cache);

        useIncremental = preClassAnalysis.execute(useIncremental && context.isIncremental(), context);

        Log.i("after pre analysis, incremental: " + useIncremental);
        Log.i("now: " + System.currentTimeMillis());

        MetaParser parser = createParser(context);
        if (useIncremental && !context.getGraph().checkFlow()) {
            useIncremental = false;
            context.clear();
        }
        Log.i("after check flow, incremental: " + useIncremental);
        Log.i("now: " + System.currentTimeMillis());

        context.getGraph().flow().clear();
        TransformInfo transformInfo = parser.parse(context.getHookClasses(), context.getGraph());

        Weaver weaver = AsmWeaver.newInstance(transformInfo, context.getGraph());
        new ContextReader(context).accept(useIncremental, new TransformProcessor(context, weaver));
        Log.i("build successfully done");
        Log.i("now: " + System.currentTimeMillis());

        writeOutputJar(getOutputJar().get().getAsFile(), outputJarsDir, outputDirsDir);
        cache.saveToLocal();
        Log.i("cache saved");
        Log.i("now: " + System.currentTimeMillis());
    }

    private AsmMetaParser createParser(TransformContext context) {
        URL[] urls = Stream.concat(context.getAllJars().stream(), context.getAllDirs().stream())
                .map(QualifiedContent::getFile)
                .map(File::toURI)
                .map(u -> {
                    try {
                        return u.toURL();
                    } catch (MalformedURLException e) {
                        throw new AssertionError(e);
                    }
                })
                .toArray(URL[]::new);
        Log.d("urls:\n" + Joiner.on("\n ").join(urls));
        ClassLoader cl = URLClassLoader.newInstance(urls, null);
        return new AsmMetaParser(cl);
    }

    private void initLog(GlobalContext global) throws IOException {
        Log.setLevel(Log.Level.valueOf(getLogLevel().getOrElse(Log.Level.INFO.name())));
        String fileName = getLogFileName().getOrElse("");
        if (!Strings.isNullOrEmpty(fileName)) {
            if (fileName.contains(File.separator)) {
                throw new IllegalArgumentException("Log file name can't contains file separator");
            }
            File logFile = new File(global.getLancetDir(), "log_" + fileName);
            Files.createParentDirs(logFile);
            Log.setImpl(FileLoggerImpl.of(logFile.getAbsolutePath()));
        }
    }

    private static Status toStatus(FileChange change) {
        ChangeType type = change.getChangeType();
        switch (type) {
            case ADDED:
                return Status.ADDED;
            case MODIFIED:
                return Status.CHANGED;
            case REMOVED:
                return Status.REMOVED;
            default:
                return Status.NOTCHANGED;
        }
    }

    private static File findRoot(File file, List<File> roots) {
        for (File root : roots) {
            if (file.toPath().startsWith(root.toPath())) {
                return root;
            }
        }
        return null;
    }

    private static void writeOutputJar(File outputJar, File outputJarsDir, File outputDirsDir) throws IOException {
        com.google.common.io.Files.createParentDirs(outputJar);
        java.nio.file.Files.deleteIfExists(outputJar.toPath());

        Set<String> seen = new HashSet<>();
        try (JarOutputStream jos = new JarOutputStream(new FileOutputStream(outputJar))) {
            addDirectoryEntries(jos, outputDirsDir, seen);
            addJarEntries(jos, outputJarsDir, seen);
        }
    }

    private static void addDirectoryEntries(JarOutputStream jos, File rootDir, Set<String> seen) throws IOException {
        if (rootDir == null || !rootDir.exists()) {
            return;
        }
        Path root = rootDir.toPath();
        try (java.util.stream.Stream<Path> paths = java.nio.file.Files.walk(root)) {
            paths.filter(java.nio.file.Files::isRegularFile)
                    .forEach(path -> {
                        String entryName = root.relativize(path).toString().replace(File.separatorChar, '/');
                        if (!seen.add(entryName)) {
                            return;
                        }
                        try {
                            jos.putNextEntry(new ZipEntry(entryName));
                            java.nio.file.Files.copy(path, jos);
                            jos.closeEntry();
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    });
        }
    }

    private static void addJarEntries(JarOutputStream jos, File jarsDir, Set<String> seen) throws IOException {
        if (jarsDir == null || !jarsDir.exists()) {
            return;
        }
        try (java.util.stream.Stream<Path> paths = java.nio.file.Files.walk(jarsDir.toPath())) {
            paths.filter(path -> java.nio.file.Files.isRegularFile(path) && path.toString().endsWith(".jar"))
                    .forEach(path -> {
                        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(path.toFile()))) {
                            ZipEntry entry;
                            while ((entry = zis.getNextEntry()) != null) {
                                if (entry.isDirectory()) {
                                    continue;
                                }
                                String entryName = entry.getName();
                                if (!seen.add(entryName)) {
                                    continue;
                                }
                                jos.putNextEntry(new ZipEntry(entryName));
                                byte[] buffer = zis.readAllBytes();
                                jos.write(buffer);
                                jos.closeEntry();
                            }
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    });
        }
    }
}
