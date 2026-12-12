package dev.trellis.core;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** A map read from a file: keeps key order and remembers the line of every key. */
public final class SMap extends LinkedHashMap<String, Object> {
    public int line;
    private final Map<String, Integer> lines = new HashMap<>();

    public SMap() {}

    public SMap(Map<String, Object> from) { putAll(from); }

    public SMap(int line) { this.line = line; }

    public void put(String key, Object value, int line) { put(key, value); lines.put(key, line); }

    public int lineOf(String key) { return lines.getOrDefault(key, line); }
}
