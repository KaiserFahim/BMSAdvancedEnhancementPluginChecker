/*
 * Decompiled with CFR 0.152.
 */
package bms.enchantcheck;

import java.util.Objects;

public final class CheckRules {
    public static Capacity capacity(boolean bl, int n, int n2, int n3) {
        int n4 = n3 > 0 ? n3 - n : n2;
        return new Capacity(bl, n, n3 > 0 ? n3 : n2 + n, bl ? Math.max(0, n4) : Integer.MAX_VALUE);
    }

    public static boolean needsLevel(int n, int n2) {
        return n == 0 || n2 > 0 && n != n2;
    }

    public static boolean hasSpace(Capacity capacity, boolean bl, boolean bl2) {
        return !capacity.limited() || bl || bl2 || capacity.free() > 0;
    }

    public record Capacity(boolean limited, int used, int total, int free) {
    }

    public static final class Escrow<T> {
        private T value;

        public T peek() {
            return this.value;
        }

        public void put(T t) {
            if (this.value != null) {
                throw new IllegalStateException("Input occupied");
            }
            this.value = Objects.requireNonNull(t);
        }

        public T take() {
            T t = this.value;
            this.value = null;
            return t;
        }
    }
}

