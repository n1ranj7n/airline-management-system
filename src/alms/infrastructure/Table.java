package alms.infrastructure;

import alms.domain.Entities.Entity;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** A tiny table: rows keyed by an auto-increment primary key. */
public class Table<T extends Entity> implements Serializable {
    private static final long serialVersionUID = 1L;
    private final Map<Long, T> rows = new LinkedHashMap<>();
    private long next = 1;

    public T insert(T row) {
        row.id = next++;
        rows.put(row.id, row);
        return row;
    }

    public T get(long id) { return rows.get(id); }
    public T remove(long id) { return rows.remove(id); }
    public List<T> all() { return new ArrayList<>(rows.values()); }
    public int size() { return rows.size(); }

    public List<T> where(Predicate<T> p) {
        List<T> out = new ArrayList<>();
        for (T r : rows.values()) if (p.test(r)) out.add(r);
        return out;
    }

    public T first(Predicate<T> p) {
        for (T r : rows.values()) if (p.test(r)) return r;
        return null;
    }

    public long peekNextId() { return next; }
}
