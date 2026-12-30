package com.osfans.mcpdict.custom;

import com.osfans.mcpdict.custom.CustomSchemes.Entry;
import com.osfans.mcpdict.custom.CustomSchemes.Language;
import com.osfans.mcpdict.custom.CustomSchemes.Scheme;
import java.util.*;

/** Projection of a scheme onto the other catalog. No database or preference writes here. */
final class SchemeLinks {
    private SchemeLinks() {}

    static Scheme partner(List<Scheme> schemes, String link) {
        if (!link.isEmpty()) for (Scheme scheme : schemes) if (link.equals(scheme.link)) return scheme;
        return null;
    }

    static boolean sameContent(Scheme a, Scheme b) {
        // Names, active selections and visibility settings belong to each tab.
        return a.entries.equals(b.entries) && new ArrayList<>(a.groups).equals(new ArrayList<>(b.groups))
                && a.groupOrder.equals(b.groupOrder) && a.colors.equals(b.colors);
    }

    private record Location(String label, String place) {}
    private static Map<Location,String> uniqueLocations(Map<String,Language> catalog) {
        Map<Location,String> index = new HashMap<>();
        for (Map.Entry<String,Language> item : catalog.entrySet()) {
            Language row = item.getValue();
            if (row.label() == null || row.label().trim().isEmpty() || row.place() == null || row.place().trim().isEmpty()) continue;
            index.merge(new Location(row.label(), row.place()), item.getKey(), (a, b) -> "");
        }
        return index;
    }

    static Map<String,String> match(Map<String,Language> source, Map<String,Language> target) {
        Map<String,String> result = new LinkedHashMap<>();
        for (String name : source.keySet()) {
            Language a = source.get(name), b = target.get(name);
            if (b != null && Objects.equals(a.label(), b.label()) && Objects.equals(a.place(), b.place()))
                result.put(name, name);
        }
        // Alternative full names require an exact, unique label AND full location on both sides.
        Map<Location,String> to = uniqueLocations(target);
        Set<String> used = new HashSet<>(result.values());
        for (var item : uniqueLocations(source).entrySet()) {
            String from = item.getValue(), dest = to.get(item.getKey());
            if (!from.isEmpty() && dest != null && !dest.isEmpty() && !result.containsKey(from) && used.add(dest))
                result.put(from, dest);
        }
        return result;
    }

    private static void ancestors(Set<String> paths, String path) {
        while (!path.isEmpty() && paths.add(path)) path = CustomSchemes.parentGroup(path);
    }

    /** Replace shared slots in source order while leaving private rows between them. */
    private static <T> List<T> merge(List<T> target, Set<T> shared, Collection<T> incoming) {
        Iterator<T> next = incoming.iterator();
        List<T> result = new ArrayList<>();
        for (T item : target) {
            if (!shared.contains(item)) result.add(item);
            else if (next.hasNext()) result.add(next.next());
        }
        while (next.hasNext()) result.add(next.next());
        return result;
    }

    static void sync(Scheme before, Scheme source, Scheme target, Map<String,String> names) {
        if (names.isEmpty()) return;
        List<Entry> projected = new ArrayList<>();
        Set<String> paths = new LinkedHashSet<>(), ids = new HashSet<>();
        for (Entry row : source.entries) {
            String name = names.get(row.language());
            if (name == null) continue;
            // Linked rows share an ID. A one-time copy must have its own IDs, even on a round trip.
            String id = target.linked() ? row.id() : UUID.randomUUID().toString();
            projected.add(new Entry(id, name, row.group(), row.color()));
            ids.add(id);
            ancestors(paths, row.group());
        }
        if (before != null) for (Entry row : before.entries)
            if (names.containsKey(row.language())) ids.add(row.id());

        Set<Entry> shared = new HashSet<>();
        Set<String> previous = new LinkedHashSet<>(), local = new LinkedHashSet<>();
        for (Entry row : target.entries) {
            if (ids.contains(row.id())) {
                shared.add(row);
                ancestors(previous, row.group());
            } else {
                ancestors(local, row.group());
            }
        }
        if (shared.isEmpty() && projected.isEmpty()) return;
        List<Entry> entries = merge(target.entries, shared, projected);
        target.entries.clear();
        target.entries.addAll(entries);

        // A local-only language keeps its original branch even if the peer removes or moves it.
        for (String path : target.groups) if (!previous.contains(path)) ancestors(local, path);
        Set<String> replace = new HashSet<>(previous);
        replace.removeAll(local);
        replace.addAll(paths);
        List<String> order = CustomSchemes.hierarchicalGroups(paths, source.groupOrder);
        List<String> merged = merge(CustomSchemes.hierarchicalGroups(target.groups, target.groupOrder), replace, order);
        target.groups.removeIf(replace::contains);
        target.groups.addAll(order);
        target.groupOrder.clear();
        target.groupOrder.addAll(CustomSchemes.hierarchicalGroups(merged, merged));
        target.colors.keySet().removeIf(path -> path.isEmpty() || replace.contains(path));
        for (var color : source.colors.entrySet())
            if (color.getKey().isEmpty() || paths.contains(color.getKey()))
                target.colors.put(color.getKey(), color.getValue());
    }
}
