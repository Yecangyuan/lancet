package me.ele.lancet.plugin.internal.context;

/**
 * Created by gengwanpeng on 17/4/28.
 * {@inheritDoc}
 */
public abstract class TargetedQualifiedContentProvider implements QualifiedContentProvider {

    /**
     * Judge the QualifiedContent type
     * @param qualifiedContent {@link JarInput} or {@link DirectoryInput}
     * @return can this provider accept this QualifiedContent.
     */
    public abstract boolean accepted(QualifiedContent qualifiedContent);

}
