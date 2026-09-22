import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

/**
 * sql - query a SQLite database file. SQLite is used INTERNALLY (the message + memory stores), and the
 * sqlite-jdbc driver is already on the classpath, but there was no TOOL to run a query against a .db/.sqlite
 * file the user points at - a very common "just look this up in my data" need.
 *   db=<path to .db/.sqlite>   (required)
 *   query=<SQL>                (required)
 * WRITE: a query can be a SELECT (read) or an UPDATE/DELETE/CREATE (write), and we can't tell cheaply which
 * the model intends, so the whole tool is gated. Opened read-write; results are returned as text rows.
 */
public class SqlTool implements Tool {

    private final FileAccess access;
    public SqlTool(FileAccess access) { this.access = access; }

    public String name() { return "sql"; }
    public String description() {
        return "Run SQL against a SQLite database file. Args: db (path to a .db/.sqlite file), query (the "
             + "SQL). A SELECT returns rows; INSERT/UPDATE/DELETE/CREATE return the number of rows changed. "
             + "Use PRAGMA table_info(name) or \"SELECT name FROM sqlite_master\" to explore the schema.";
    }
    public List<String> argNames() { return List.of("db", "query"); }
    public List<String> requiredArgs() { return List.of("db", "query"); }
    public Risk risk() { return Risk.WRITE; }
    public String planHint() {
        return "choose me to look things up in a .db/.sqlite file with SQL; not for plain text files (fs.read) or CSV";
    }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String db = Proc.str(args, "db");
        String query = Proc.str(args, "query");
        if (db == null) return ToolResult.fail("need 'db' (path to a SQLite file)");
        if (query == null) return ToolResult.fail("need 'query' (the SQL to run)");

        java.nio.file.Path dbP = access.resolve(db);
        if (dbP == null) return ToolResult.fail("db path isn't inside an allowed folder");
        if (!dbP.toFile().exists()) return ToolResult.fail("no such database file: " + dbP);

        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            return ToolResult.fail("SQLite driver not on the classpath");
        }

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + dbP);
             Statement st = conn.createStatement()) {
            st.setQueryTimeout(30);
            boolean hasResultSet = st.execute(query);
            if (!hasResultSet) {
                int n = st.getUpdateCount();
                return ToolResult.ok(n < 0 ? "OK" : n + " row(s) changed");
            }
            try (ResultSet rs = st.getResultSet()) {
                return ToolResult.ok(format(rs));
            }
        } catch (Exception e) {
            return ToolResult.fail("SQL error: " + e.getMessage());
        }
    }

    /** Render a result set as a compact header + pipe-separated rows, capped so a huge table can't flood. */
    private static String format(ResultSet rs) throws Exception {
        ResultSetMetaData md = rs.getMetaData();
        int cols = md.getColumnCount();
        StringBuilder sb = new StringBuilder();
        for (int c = 1; c <= cols; c++) { if (c > 1) sb.append(" | "); sb.append(md.getColumnLabel(c)); }
        sb.append('\n');
        int rows = 0;
        final int CAP = 200;
        while (rs.next()) {
            if (rows >= CAP) { sb.append("… (truncated at ").append(CAP).append(" rows)\n"); break; }
            for (int c = 1; c <= cols; c++) {
                if (c > 1) sb.append(" | ");
                Object v = rs.getObject(c);
                sb.append(v == null ? "NULL" : String.valueOf(v));
            }
            sb.append('\n');
            rows++;
        }
        if (rows == 0) return "(no rows)";
        return sb.toString().strip();
    }
}
