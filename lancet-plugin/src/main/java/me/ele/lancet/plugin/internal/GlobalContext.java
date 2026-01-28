package me.ele.lancet.plugin.internal;

import org.gradle.api.Project;

import java.io.File;

/**
 * Created by gengwanpeng on 17/4/26.
 */
public class GlobalContext {

    private Project project;
    private File lancetDir;

    public GlobalContext(Project project) {
        this(project, null);
    }

    public GlobalContext(Project project, File lancetDir) {
        this.project = project;
        this.lancetDir = lancetDir;
    }


    public File getLancetDir() {
        if (lancetDir != null) {
            return lancetDir;
        }
        return new File(project.getBuildDir(), "lancet");
    }
}
