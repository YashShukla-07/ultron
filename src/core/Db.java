import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * One shared SQLite connection for Vyom's knowledge stores (memory, lessons, playbook, habits).
 *
 * The handle returned by {@link #get()} is a CLOSE-GUARD proxy: calling {@code close()} on it - including
 * implicitly through try-with-resources, which several stores use - is a no-op.  Without this, a single
 * store's {@code try (Connection c = Db.get()) { ... }} block would close the shared connection, and the
 * next {@code Db.get()} would hand back a dead handle to every other store (which then fail silently in
 * their {@code catch}).  Statements and result sets opened on the handle still close normally.
 *
 * The real connection is (re)opened only when it is null or has genuinely been closed (e.g. at shutdown).
 */
public class Db {
    private static volatile Connection real;    // the genuine JDBC connection
    private static volatile Connection guard;   // close-proof view handed to callers

    public static synchronized Connection get() {
        try {
            if (real == null || real.isClosed()) reopen();
        } catch (SQLException e) {
            reopen();
        }
        return guard;
    }

    private static void reopen() {
        Path dbPath = Paths.get(AppDirs.workspace(), "vyom.db");
        real = open(dbPath);
        guard = (real == null) ? null : closeGuard(real);
    }

    /** A Connection view whose close() does nothing; every other call delegates to the shared connection. */
    private static Connection closeGuard(Connection target) {
        return (Connection) Proxy.newProxyInstance(
            Db.class.getClassLoader(),
            new Class<?>[]{ Connection.class },
            (proxy, method, args) -> {
                if ("close".equals(method.getName())) return null;   // callers may not close the shared handle
                try {
                    return method.invoke(target, args);
                } catch (InvocationTargetException e) {
                    throw e.getCause();
                }
            });
    }

    /** Really close the shared connection. Intended for shutdown; get() will transparently reopen if used after. */
    public static synchronized void shutdown() {
        try { if (real != null) real.close(); } catch (SQLException ignored) {}
        real = null;
        guard = null;
    }

    /** Opens a fresh, un-guarded connection (used by get() and by tests that want an isolated db file). */
    public static Connection open(Path path) {
        try {
            Class.forName("org.sqlite.JDBC");
            Connection c = DriverManager.getConnection("jdbc:sqlite:" + path.toString());
            initSchema(c);
            return c;
        } catch (Exception e) {
            System.err.println("Failed to open SQLite database at " + path + ": " + e.getMessage());
            return null;
        }
    }

    private static void initSchema(Connection c) throws SQLException {
        try (Statement stmt = c.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS memory (" +
                         "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                         "fact TEXT UNIQUE NOT NULL, " +
                         "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");

            stmt.execute("CREATE TABLE IF NOT EXISTS lessons (" +
                         "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                         "content TEXT UNIQUE NOT NULL, " +
                         "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");

            stmt.execute("CREATE TABLE IF NOT EXISTS playbook (" +
                         "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                         "content TEXT UNIQUE NOT NULL, " +
                         "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");

            // Skill confidence (BRAIN-ROADMAP §D Phase 4; Part 06 basal-ganglia skill automation): a skill's
            // confidence rises when it runs with LOW prediction error (Sanchalan) and falls on surprise -
            // driven by the error, not the raw rep count. One row per skill key (a tool / a proven chain).
            stmt.execute("CREATE TABLE IF NOT EXISTS skill_confidence (" +
                         "skill TEXT PRIMARY KEY, " +
                         "confidence REAL NOT NULL, " +
                         "samples INTEGER NOT NULL)");

            stmt.execute("CREATE TABLE IF NOT EXISTS habits (" +
                         "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                         "goal TEXT NOT NULL, " +
                         "epoch_ms INTEGER NOT NULL)");

            // Multimodal memory: the images (and, when wired, audio) Vyom has seen, each stored with its
            // text UNDERSTANDING (Vision description + OCR'd words, or a transcript) so it is recallable by
            // meaning and the original file can be brought back. See MediaMemory.
            stmt.execute("CREATE TABLE IF NOT EXISTS media (" +
                         "id TEXT PRIMARY KEY, " +
                         "kind TEXT NOT NULL, " +
                         "path TEXT, " +
                         "source TEXT, " +
                         "ts INTEGER NOT NULL, " +
                         "caption TEXT, " +
                         "understanding TEXT)");
        }
    }
}
