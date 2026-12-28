package zombie.plz;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import se.krka.kahlua.vm.KahluaUtil;

/** Storage for a Lua table: same answers and same order as LinkedHashMap, at about a third of its size. */
public final class PLZLuaMap implements Map<Object, Object> {
    private static final Object[] NONE = new Object[0];
    private static final Object NULL_KEY = new Object();
    private static final int SCAN_LIMIT = 8;
    private static final int BYTE_LIMIT = 120;
    private static final int CHAR_LIMIT = 65000;

    private static final int LIST = -1;

    // A list holds the values for keys 1..size. Otherwise key and value pairs in insertion order, with gaps.
    private Object[] slots = NONE;
    private Object index;
    private int used = LIST;
    private int size;

    @Override
    public int size() {
        return this.size;
    }

    @Override
    public boolean isEmpty() {
        return this.size == 0;
    }

    /** The table is exactly the values 1..size. */
    public boolean isList() {
        return this.used == LIST;
    }

    @Override
    public Object get(Object key) {
        Object[] s = this.slots;
        if (this.used == LIST) {
            int i = listIndex(key);
            return i >= 0 && i < this.size && i < s.length ? s[i] : null;
        }
        int at = this.find(key == null ? NULL_KEY : key);
        return at < 0 ? null : s[at + 1];
    }

    @Override
    public boolean containsKey(Object key) {
        if (this.used == LIST) {
            int i = listIndex(key);
            return i >= 0 && i < this.size;
        }
        return this.find(key == null ? NULL_KEY : key) >= 0;
    }

    @Override
    public Object put(Object key, Object value) {
        if (this.used == LIST) {
            int i = listIndex(key);
            if (i >= 0 && i < this.size) {
                Object old = this.slots[i];
                this.slots[i] = value;
                return old;
            }
            if (i == this.size) {
                if (i == this.slots.length) {
                    this.slots = Arrays.copyOf(this.slots, grown(i));
                }
                this.slots[i] = value;
                this.size++;
                return null;
            }
            this.leaveList();
        }

        if (key == null) {
            key = NULL_KEY;
        }
        int at = this.find(key);
        if (at >= 0) {
            Object old = this.slots[at + 1];
            this.slots[at + 1] = value;
            return old;
        }
        if (2 * this.used == this.slots.length) {
            this.makeRoom();
        }
        at = 2 * this.used;
        this.slots[at + 1] = value;
        this.slots[at] = key;
        this.used++;
        this.size++;
        if (this.index != null) {
            link(this.index, key, this.used);
        }
        return null;
    }

    @Override
    public Object remove(Object key) {
        if (this.used == LIST) {
            int i = listIndex(key);
            if (i < 0 || i >= this.size) {
                return null;
            }
            if (i == this.size - 1) {
                Object old = this.slots[i];
                this.slots[i] = null;
                this.size--;
                return old;
            }
            this.leaveList();
        }

        int at = this.find(key == null ? NULL_KEY : key);
        if (at < 0) {
            return null;
        }
        Object old = this.slots[at + 1];
        this.removeAt(at);
        return old;
    }

    @Override
    public void clear() {
        this.slots = NONE;
        this.index = null;
        this.used = LIST;
        this.size = 0;
    }

    @Override
    public Set<Object> keySet() {
        return new AbstractSet<>() {
            @Override
            public Iterator<Object> iterator() {
                Walk walk = new Walk();
                return new Iterator<>() {
                    @Override
                    public boolean hasNext() {
                        return walk.hasNext();
                    }

                    @Override
                    public Object next() {
                        return walk.next().getKey();
                    }

                    @Override
                    public void remove() {
                        walk.remove();
                    }
                };
            }

            @Override
            public int size() {
                return PLZLuaMap.this.size;
            }

            @Override
            public boolean contains(Object key) {
                return PLZLuaMap.this.containsKey(key);
            }

            @Override
            public boolean remove(Object key) {
                boolean had = PLZLuaMap.this.containsKey(key);
                PLZLuaMap.this.remove(key);
                return had;
            }

            @Override
            public void clear() {
                PLZLuaMap.this.clear();
            }

            @Override
            public Object[] toArray() {
                return PLZLuaMap.this.keys();
            }
        };
    }

    @Override
    public Set<Map.Entry<Object, Object>> entrySet() {
        return new AbstractSet<>() {
            @Override
            public Iterator<Map.Entry<Object, Object>> iterator() {
                return new Walk();
            }

            @Override
            public int size() {
                return PLZLuaMap.this.size;
            }

            @Override
            public void clear() {
                PLZLuaMap.this.clear();
            }
        };
    }

    @Override
    public Collection<Object> values() {
        return this.copy().values();
    }

    @Override
    public boolean containsValue(Object value) {
        return this.copy().containsValue(value);
    }

    @Override
    public void putAll(Map<?, ?> from) {
        for (Map.Entry<?, ?> e : from.entrySet()) {
            this.put(e.getKey(), e.getValue());
        }
    }

    @Override
    public boolean equals(Object other) {
        return other == this || other instanceof Map<?, ?> && this.copy().equals(other);
    }

    @Override
    public int hashCode() {
        return this.copy().hashCode();
    }

    @Override
    public String toString() {
        return this.copy().toString();
    }

    private LinkedHashMap<Object, Object> copy() {
        LinkedHashMap<Object, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<Object, Object> e : this.entrySet()) {
            copy.put(e.getKey(), e.getValue());
        }
        return copy;
    }

    private Object[] keys() {
        Object[] keys = new Object[this.size];
        if (this.used == LIST) {
            for (int i = 0; i < keys.length; i++) {
                keys[i] = KahluaUtil.toDouble((long) (i + 1));
            }
            return keys;
        }
        Object[] s = this.slots;
        int n = 0;
        for (int i = 0; i < 2 * this.used && n < keys.length; i += 2) {
            if (s[i] != null) {
                keys[n++] = s[i] == NULL_KEY ? null : s[i];
            }
        }
        return keys;
    }

    private static int listIndex(Object key) {
        if (key instanceof Double d) {
            double v = d;
            int i = (int) v;
            return i == v && i > 0 ? i - 1 : -1;
        }
        return -1;
    }

    private static int grown(int n) {
        return n < 4 ? n + 2 : n + (n >> 1);
    }

    private void leaveList() {
        int n = this.size;
        if (n > 0) {
            Object[] pairs = new Object[2 * grown(n)];
            for (int i = 0; i < n; i++) {
                pairs[2 * i] = KahluaUtil.toDouble((long) (i + 1));
                pairs[2 * i + 1] = this.slots[i];
            }
            this.slots = pairs;
        } else {
            this.slots = NONE;
        }
        this.used = n;
        this.reindex();
    }

    private void makeRoom() {
        int pairs = this.used;
        if (this.size <= pairs - (pairs >> 2) - 1) {
            this.closeGaps(new Object[this.slots.length]);
        } else if (this.size < pairs) {
            this.closeGaps(new Object[2 * grown(pairs)]);
        } else {
            this.slots = Arrays.copyOf(this.slots, 2 * grown(pairs));
        }
        this.reindex();
    }

    private void closeGaps(Object[] to) {
        Object[] from = this.slots;
        int n = 0;
        for (int i = 0; i < 2 * this.used; i += 2) {
            if (from[i] != null) {
                to[n++] = from[i];
                to[n++] = from[i + 1];
            }
        }
        this.slots = to;
        this.used = n / 2;
    }

    private void reindex() {
        int pairs = this.slots.length / 2;
        if (pairs <= SCAN_LIMIT) {
            this.index = null;
            return;
        }
        int cells = Integer.highestOneBit(2 * pairs - 1) << 1;
        Object fresh = pairs <= BYTE_LIMIT ? new byte[cells] : pairs <= CHAR_LIMIT ? new char[cells] : new int[cells];
        for (int i = 0; i < this.used; i++) {
            if (this.slots[2 * i] != null) {
                link(fresh, this.slots[2 * i], i + 1);
            }
        }
        this.index = fresh;
    }

    private static void link(Object index, Object key, int pair) {
        int h = hash(key);
        if (index instanceof byte[] cells) {
            int mask = cells.length - 1;
            int c = h & mask;
            while (cells[c] != 0) {
                c = c + 1 & mask;
            }
            cells[c] = (byte) pair;
        } else if (index instanceof char[] cells) {
            int mask = cells.length - 1;
            int c = h & mask;
            while (cells[c] != 0) {
                c = c + 1 & mask;
            }
            cells[c] = (char) pair;
        } else {
            int[] cells = (int[]) index;
            int mask = cells.length - 1;
            int c = h & mask;
            while (cells[c] != 0) {
                c = c + 1 & mask;
            }
            cells[c] = pair;
        }
    }

    private int find(Object key) {
        Object[] s = this.slots;
        Object ix = this.index;
        if (ix == null) {
            int end = Math.min(2 * this.used, s.length);
            for (int i = 0; i < end; i += 2) {
                if (s[i] == key) {
                    return i;
                }
            }
            if (key instanceof String text) {
                int h = text.hashCode();
                for (int i = 0; i < end; i += 2) {
                    if (s[i] instanceof String t && t.hashCode() == h && t.equals(text)) {
                        return i;
                    }
                }
                return -1;
            }
            for (int i = 0; i < end; i += 2) {
                if (s[i] != null && same(key, s[i])) {
                    return i;
                }
            }
            return -1;
        }

        int h = hash(key);
        if (ix instanceof byte[] cells) {
            int mask = cells.length - 1;
            for (int c = h & mask, pair; (pair = cells[c]) != 0; c = c + 1 & mask) {
                int i = 2 * pair - 2;
                if (i < s.length && same(key, s[i])) {
                    return i;
                }
            }
        } else if (ix instanceof char[] cells) {
            int mask = cells.length - 1;
            for (int c = h & mask, pair; (pair = cells[c]) != 0; c = c + 1 & mask) {
                int i = 2 * pair - 2;
                if (i < s.length && same(key, s[i])) {
                    return i;
                }
            }
        } else {
            int[] cells = (int[]) ix;
            int mask = cells.length - 1;
            for (int c = h & mask, pair; (pair = cells[c]) != 0; c = c + 1 & mask) {
                int i = 2 * pair - 2;
                if (i < s.length && same(key, s[i])) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static boolean same(Object key, Object stored) {
        if (key == stored) {
            return true;
        }
        if (key instanceof String text) {
            return stored instanceof String t && t.hashCode() == text.hashCode() && t.equals(text);
        }
        if (key instanceof Double d) {
            return stored instanceof Double e && Double.doubleToLongBits(d) == Double.doubleToLongBits(e);
        }
        return stored != null && key.equals(stored);
    }

    // The emptied pair keeps its index cell, so a probe walks past it. Cells are rebuilt whenever pairs move.
    private void removeAt(int at) {
        this.slots[at] = null;
        this.slots[at + 1] = null;
        this.size--;
        if (this.size == 0) {
            this.slots = NONE;
            this.index = null;
            this.used = LIST;
        } else if (at == 2 * this.used - 2 && this.index == null) {
            this.used--;
        }
    }

    private static int hash(Object key) {
        int h = key instanceof String text ? text.hashCode() : key instanceof Double d ? Double.hashCode(d) : key.hashCode();
        h *= 0x9E3779B9;
        return h ^ h >>> 16;
    }

    private final class Walk implements Iterator<Map.Entry<Object, Object>> {
        private int next;
        private int last = -1;

        Walk() {
            this.skip();
        }

        private void skip() {
            if (PLZLuaMap.this.used != LIST) {
                while (this.next < PLZLuaMap.this.used && PLZLuaMap.this.slots[2 * this.next] == null) {
                    this.next++;
                }
            }
        }

        @Override
        public boolean hasNext() {
            return this.next < (PLZLuaMap.this.used == LIST ? PLZLuaMap.this.size : PLZLuaMap.this.used);
        }

        @Override
        public Map.Entry<Object, Object> next() {
            if (!this.hasNext()) {
                throw new NoSuchElementException();
            }
            int i = this.last = this.next++;
            this.skip();
            boolean list = PLZLuaMap.this.used == LIST;
            Object key = list ? KahluaUtil.toDouble((long) (i + 1)) : PLZLuaMap.this.slots[2 * i];
            Object value = PLZLuaMap.this.slots[list ? i : 2 * i + 1];
            return new AbstractMap.SimpleEntry<>(key == NULL_KEY ? null : key, value) {
                @Override
                public Object setValue(Object changed) {
                    PLZLuaMap.this.put(this.getKey(), changed);
                    return super.setValue(changed);
                }
            };
        }

        @Override
        public void remove() {
            if (this.last < 0) {
                throw new IllegalStateException();
            }
            if (PLZLuaMap.this.used == LIST) {
                PLZLuaMap.this.leaveList();
            }
            PLZLuaMap.this.removeAt(2 * this.last);
            this.last = -1;
        }
    }
}
