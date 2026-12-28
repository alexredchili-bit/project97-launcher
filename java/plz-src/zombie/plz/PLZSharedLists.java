package zombie.plz;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Recipe inputs mostly hold the same few item and fluid lists; equal ones become one list. */
public final class PLZSharedLists {
    private static final HashMap<Key, ArrayList<?>> shared = new HashMap<>();

    private PLZSharedLists() {
    }

    @SuppressWarnings("unchecked")
    public static synchronized <T> ArrayList<T> share(List<T> list) {
        if (list.isEmpty()) {
            return new ArrayList<>(0);
        }
        Key key = new Key(list);
        ArrayList<T> first = (ArrayList<T>)shared.get(key);
        if (first == null) {
            first = new ArrayList<>(list);
            shared.put(new Key(first), first);
        }
        return first;
    }

    public static synchronized void forget() {
        shared.clear();
    }

    private static final class Key {
        private final List<?> list;
        private final int hash;

        private Key(List<?> list) {
            this.list = list;
            int h = list.size();
            for (int i = 0; i < list.size(); i++) {
                h = h * 31 + (list.get(i) instanceof String s ? s.hashCode() : System.identityHashCode(list.get(i)));
            }
            this.hash = h;
        }

        @Override
        public int hashCode() {
            return this.hash;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Key other) || other.hash != this.hash || other.list.size() != this.list.size()) {
                return false;
            }
            for (int i = 0; i < this.list.size(); i++) {
                Object a = this.list.get(i);
                Object b = other.list.get(i);
                if (a != b && !(a instanceof String && a.equals(b))) {
                    return false;
                }
            }
            return true;
        }
    }
}
