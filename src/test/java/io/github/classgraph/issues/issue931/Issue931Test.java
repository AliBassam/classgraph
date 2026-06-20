package io.github.classgraph.issues.issue931;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import io.github.classgraph.ClassGraph;
import io.github.classgraph.ScanResult;

/**
 * Issue 931: SimpleThreadFactory allocated a new ThreadGroup("ClassGraph-thread-group") on every newThread()
 * call. Each scan spawns several worker threads, so repeated scanning leaked O(threads * scans) ThreadGroup
 * instances. These resisted GC when anchored by JNI global roots, causing heap exhaustion in long-running
 * processes.
 *
 * <p>
 * The fix moves ThreadGroup allocation to factory construction time and shares a single static fallback group
 * across all factory instances. After N scans there must be at most one "ClassGraph-thread-group" in the
 * process ThreadGroup tree.
 */
public class Issue931Test {
    private static final String THREAD_GROUP_NAME = "ClassGraph-thread-group";

    @Test
    public void repeatedScansDoNotLeakThreadGroups() {
        final int scanCount = 5;
        for (int i = 0; i < scanCount; i++) {
            try (ScanResult ignored = new ClassGraph().acceptPackages("java.lang").scan()) {
                // scan completes; all worker threads finish before close() returns
            }
        }

        // Walk the full ThreadGroup tree from the root to count ClassGraph groups.
        ThreadGroup root = Thread.currentThread().getThreadGroup();
        while (root.getParent() != null) {
            root = root.getParent();
        }
        final ThreadGroup[] groups = new ThreadGroup[2048];
        final int total = root.enumerate(groups, /* recurse= */true);

        int classGraphGroupCount = 0;
        for (int i = 0; i < total; i++) {
            if (THREAD_GROUP_NAME.equals(groups[i].getName())) {
                classGraphGroupCount++;
            }
        }

        assertThat(classGraphGroupCount)
                .as("only one ClassGraph-thread-group should exist regardless of how many scans ran")
                .isLessThanOrEqualTo(1);
    }
}
