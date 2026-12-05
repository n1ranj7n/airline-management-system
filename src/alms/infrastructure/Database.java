package alms.infrastructure;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Supplier;

/**
 * Transaction manager and connection factory. {@link #tx(Supplier)} snapshots the whole store, runs the work,
 * persists on success and restores the snapshot on any failure, so a failed booking, payment or refund never
 * leaves a partial change (NF5). Nested calls join the outer transaction.
 */
public final class Database {
    private Store store;
    private final Path file;
    private int depth;

    private Database(Store store, Path file) {
        this.store = store;
        this.file = file;
    }

    /** Disposable in-memory database used by unit tests. */
    public static Database inMemory() { return new Database(new Store(), null); }

    /** Opens (or creates) the database file. */
    public static Database open(Path file) {
        try {
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            if (Files.exists(file)) {
                try (ObjectInputStream in = new ObjectInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
                    return new Database((Store) in.readObject(), file);
                } catch (InvalidClassException | ClassNotFoundException e) {
                    Path backup = file.resolveSibling(file.getFileName() + ".incompatible");
                    Files.move(file, backup, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            return new Database(new Store(), file);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot open database file " + file, e);
        }
    }

    /** Current store. Repositories must call this on every access because rollback replaces the instance. */
    public Store s() { return store; }

    public synchronized <T> T tx(Supplier<T> work) {
        if (depth > 0) return work.get();
        byte[] snapshot = serialize(store);
        depth = 1;
        try {
            T result = work.get();
            persist();
            return result;
        } catch (RuntimeException | Error e) {
            store = deserialize(snapshot);
            throw e;
        } finally {
            depth = 0;
        }
    }

    public void tx(Runnable work) {
        tx(() -> { work.run(); return null; });
    }

    private void persist() {
        if (file == null) return;
        try {
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (ObjectOutputStream out = new ObjectOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {
                out.writeObject(store);
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot save database", e);
        }
    }

    /** Documented backup method (NF12): copies the database file to the given path. */
    public synchronized void backupTo(Path target) throws IOException {
        if (file == null) throw new IOException("In-memory database cannot be backed up.");
        persist();
        Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private static byte[] serialize(Store s) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (ObjectOutputStream out = new ObjectOutputStream(bos)) { out.writeObject(s); }
            return bos.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Store deserialize(byte[] bytes) {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
            return (Store) in.readObject();
        } catch (IOException | ClassNotFoundException e) {
            throw new IllegalStateException("Rollback failed", e);
        }
    }
}
