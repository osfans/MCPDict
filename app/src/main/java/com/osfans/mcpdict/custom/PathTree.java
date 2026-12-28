package com.osfans.mcpdict.custom;

import java.util.*;

/** The empty path, when supplied, is the selectable "all" row, never a parent button. */
public final class PathTree {
    private final char separator;
    private final Map<String, List<String>> children = new LinkedHashMap<>();
    private final Set<String> expanded = new HashSet<>();
    private final List<String> visible = new ArrayList<>();
    private boolean showRoot;

    public PathTree(char separator, Collection<String> paths, Collection<String> selected) {
        this.separator = separator;
        for (String path : paths) add(path);
        for (String path : selected) reveal(path);
        rebuild();
    }

    private void add(String path) {
        if (path.isEmpty()) {
            showRoot = true;
            return;
        }
        String parent = "";
        for (String part : path.split(String.valueOf(separator))) {
            if (part.isEmpty()) continue;
            String next = parent.isEmpty() ? part : parent + separator + part;
            if (!children.containsKey(next)) {
                children.computeIfAbsent(parent, key -> new ArrayList<>()).add(next);
                children.put(next, new ArrayList<>());
            }
            parent = next;
        }
    }

    private void reveal(String path) {
        for (int i = path.indexOf(separator); i >= 0; i = path.indexOf(separator, i + 1))
            expanded.add(path.substring(0, i));
    }

    public void addAndReveal(String path) {
        add(path);
        reveal(path);
        rebuild();
    }

    public boolean contains(String path) {
        return path.isEmpty() ? showRoot : children.containsKey(path);
    }

    public boolean hasChildren(String path) {
        return !path.isEmpty() && !children.getOrDefault(path, Collections.emptyList()).isEmpty();
    }

    public boolean isExpanded(String path) { return expanded.contains(path); }

    public void toggle(String path) {
        if (!hasChildren(path)) return;
        if (!expanded.add(path)) {
            expanded.remove(path);
            expanded.removeIf(key -> key.startsWith(path + separator));
        }
        rebuild();
    }

    public List<String> rows() { return Collections.unmodifiableList(visible); }
    public String label(String path) { return path.substring(path.lastIndexOf(separator) + 1); }
    public int depth(String path) {
        int depth = 0;
        for (int i = 0; i < path.length(); i++) if (path.charAt(i) == separator) depth++;
        return depth;
    }

    private void rebuild() {
        visible.clear();
        if (showRoot) visible.add("");
        append("");
    }

    private void append(String parent) {
        for (String child : children.getOrDefault(parent, Collections.emptyList())) {
            visible.add(child);
            if (expanded.contains(child)) append(child);
        }
    }
}
