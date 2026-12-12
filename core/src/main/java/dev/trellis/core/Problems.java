package dev.trellis.core;

import java.util.ArrayList;
import java.util.List;

/** Collects errors and warnings with the place they come from. */
public final class Problems {
    /** {@code path} is the component path, e.g. {@code body[2].children[0].width}; line 0 = unknown. */
    public record Problem(boolean error, String file, int line, String path, String message) {
        @Override
        public String toString() {
            StringBuilder b = new StringBuilder(error ? "error: " : "warning: ");
            if (!file.isEmpty()) b.append(file);
            if (line > 0) b.append(':').append(line);
            if (!file.isEmpty() || line > 0) b.append(' ');
            if (!path.isEmpty()) b.append(path).append(": ");
            return b.append(message).toString();
        }
    }

    private static final int MAX = 100;
    private final List<Problem> list = new ArrayList<>();
    private final String file;

    public Problems(String file) { this.file = file; }

    public void error(int line, String path, String message) { add(true, line, path, message); }

    public void warn(int line, String path, String message) { add(false, line, path, message); }

    private void add(boolean error, int line, String path, String message) {
        Problem p = new Problem(error, file, line, path, message);
        if (list.size() < MAX && !list.contains(p)) list.add(p);
    }

    public void addAll(List<Problem> more) { for (Problem p : more) if (list.size() < MAX && !list.contains(p)) list.add(p); }

    public List<Problem> list() { return List.copyOf(list); }

    public boolean hasErrors() { return list.stream().anyMatch(Problem::error); }
}
