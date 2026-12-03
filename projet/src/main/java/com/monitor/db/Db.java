package com.monitor.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import javax.sql.DataSource;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Acces a la base. Par defaut : H2 fichier dans le dossier utilisateur (aucune installation).
 * Pour MySQL : definir DB_URL, DB_USER, DB_PASS (variables d'environnement).
 */
public final class Db {
    private static final Logger LOG = Logger.getLogger(Db.class.getName());
    private static HikariDataSource ds;

    private Db() {}

    static String cfg(String key, String def) {
        String v = System.getProperty(key);
        if (v == null || v.isBlank()) v = System.getenv(key);
        return (v == null || v.isBlank()) ? def : v;
    }

    public static synchronized DataSource get() {
        if (ds == null) {
            String home = System.getProperty("user.home").replace('\\', '/');
            String defUrl = "jdbc:h2:file:" + home
                    + "/monitoring-db;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
            HikariConfig c = new HikariConfig();
            String url = cfg("DB_URL", defUrl);
            c.setJdbcUrl(url);
            // Sous Tomcat, DriverManager ne voit pas toujours les drivers du .war :
            // on indique donc la classe du driver explicitement.
            c.setDriverClassName(url.startsWith("jdbc:mysql")
                    ? "com.mysql.cj.jdbc.Driver" : "org.h2.Driver");
            c.setUsername(cfg("DB_USER", "sa"));
            c.setPassword(cfg("DB_PASS", ""));
            c.setMaximumPoolSize(10);
            ds = new HikariDataSource(c);
        }
        return ds;
    }

    /** Execute schema.sql ; une erreur "existe deja" (index) est ignoree. */
    public static void initSchema() throws Exception {
        String sql;
        try (InputStream in = Db.class.getResourceAsStream("/schema.sql")) {
            if (in == null) throw new IllegalStateException("schema.sql introuvable");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        StringBuilder clean = new StringBuilder();
        for (String line : sql.split("\n")) {
            if (!line.trim().startsWith("--")) clean.append(line).append('\n');
        }
        try (Connection c = get().getConnection(); Statement st = c.createStatement()) {
            for (String stmt : clean.toString().split(";")) {
                if (stmt.isBlank()) continue;
                try {
                    st.execute(stmt);
                } catch (Exception e) {
                    LOG.log(Level.FINE, "Instruction ignoree : " + e.getMessage());
                }
            }
        }
    }

    public static synchronized void close() {
        if (ds != null) {
            ds.close();
            ds = null;
        }
    }
}
