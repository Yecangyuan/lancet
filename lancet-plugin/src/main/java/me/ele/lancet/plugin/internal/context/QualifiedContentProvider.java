package me.ele.lancet.plugin.internal.context;

import java.io.IOException;

/**
 * Created by gengwanpeng on 17/4/28.
 *
 * Unzip QualifiedContent and provide single class for inout ClassFetcher.
 * QualifiedContent may be one of {@link JarInput} and {@link DirectoryInput}.
 * So there are two child of QualifiedContentProvider {@link JarContentProvider} and {@link DirectoryContentProvider}
 *
 */
public interface QualifiedContentProvider {

    /**
     * start accept the classes
     * @param content
     * @param processor
     * @throws IOException
     */
    void forEach(QualifiedContent content, ClassFetcher processor) throws IOException;



}
