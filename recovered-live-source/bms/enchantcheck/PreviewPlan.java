/*
 * Decompiled with CFR 0.152.
 */
package bms.enchantcheck;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class PreviewPlan {
    private final LinkedHashMap<String, Integer> choices = new LinkedHashMap();

    public Map<String, Integer> entries() {
        return Collections.unmodifiableMap(this.choices);
    }

    public int level(String string) {
        return this.choices.getOrDefault(string, 0);
    }

    public void choose(String string, int n) {
        if (n < 1) {
            throw new IllegalArgumentException("Positive level required");
        }
        this.choices.put(string, n);
    }

    public void remove(String string) {
        this.choices.remove(string);
    }

    public void clear() {
        this.choices.clear();
    }

    public int size() {
        return this.choices.size();
    }
}

