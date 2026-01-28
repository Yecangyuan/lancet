package me.ele.lancet.plugin;

import com.android.build.api.artifact.ScopedArtifact;
import com.android.build.api.variant.AndroidComponentsExtension;
import com.android.build.api.variant.ScopedArtifacts;

import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.ProjectConfigurationException;
import org.gradle.api.tasks.TaskProvider;

import java.util.concurrent.atomic.AtomicBoolean;

public class LancetPlugin implements Plugin<Project> {

    @Override
    public void apply(Project project) {
        AtomicBoolean configured = new AtomicBoolean(false);

        project.getPlugins().withId("com.android.application", plugin -> configure(project, configured));
        project.getPlugins().withId("com.android.library", plugin -> configure(project, configured));

        project.afterEvaluate(p -> {
            if (!configured.get()) {
                throw new ProjectConfigurationException("Need android application/library plugin to be applied first", (Throwable) null);
            }
        });
    }

    private void configure(Project project, AtomicBoolean configured) {
        if (!configured.compareAndSet(false, true)) {
            return;
        }

        LancetExtension lancetExtension = project.getExtensions().create("lancet", LancetExtension.class);
        AndroidComponentsExtension<?, ?, ?> androidComponents =
                project.getExtensions().getByType(AndroidComponentsExtension.class);

        androidComponents.onVariants(androidComponents.selector().all(), variant -> {
            String variantName = variant.getName();
            String taskName = "lancetTransform" + capitalize(variantName);
            TaskProvider<LancetTransform> taskProvider = project.getTasks().register(taskName, LancetTransform.class, task -> {
                task.getIncremental().set(project.provider(lancetExtension::getIncremental));
                task.getLogLevel().set(project.provider(() -> lancetExtension.getLogLevel().name()));
                task.getLogFileName().set(project.provider(() -> {
                    String name = lancetExtension.getFileName();
                    return name == null ? "" : name;
                }));
                task.getLancetDir().set(project.getLayout().getBuildDirectory().dir("lancet/" + variantName));
            });

            variant.getArtifacts().forScope(ScopedArtifacts.Scope.ALL)
                    .use(taskProvider)
                    .toTransform(
                            ScopedArtifact.CLASSES.INSTANCE,
                            LancetTransform::getAllJars,
                            LancetTransform::getAllDirectories,
                            LancetTransform::getOutputJar
                    );
        });
    }

    private static String capitalize(String name) {
        if (name == null || name.isEmpty()) {
            return "";
        }
        return name.substring(0, 1).toUpperCase() + name.substring(1);
    }
}
