package application;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

/**
 * Each operation owns its JDBC connection. The local keeper avoids reopening the H2 file on every
 * click.
 */
final class DBConnection implements AutoCloseable {
  private final String url, user, password;
  private Connection keeper;

  DBConnection(String url, String user, String password) {
    this.url = url;
    this.user = user;
    this.password = password;
  }

  static DBConnection configured() throws IOException {
    String mysql = System.getenv("ZWADA_DB_URL");
    if (mysql != null && !mysql.isBlank()) {
      String username = System.getenv("ZWADA_DB_USER");
      String pass = System.getenv("ZWADA_DB_PASSWORD");
      if (!mysql.startsWith("jdbc:mysql://")
          || username == null
          || username.isBlank()
          || pass == null)
        throw new IllegalArgumentException(
            "Set the MySQL JDBC URL, database user and password. See README.");
      return new DBConnection(mysql, username, pass);
    }
    Path folder = Path.of(System.getProperty("user.home"), ".zwada");
    Files.createDirectories(folder);
    return local("file:" + folder.resolve("restaurant-v2").toAbsolutePath());
  }

  static DBConnection local(String location) {
    return new DBConnection("jdbc:h2:" + location + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE", "sa", "");
  }

  String mode() {
    return url.startsWith("jdbc:h2:") ? "Local database" : "MySQL";
  }

  private Connection open() throws SQLException {
    return DriverManager.getConnection(url, user, password);
  }

  synchronized void initialize() throws SQLException, IOException {
    if (url.startsWith("jdbc:h2:") && keeper == null) keeper = open();
    try (Connection c = open();
        Statement sql = c.createStatement()) {
      Set<String> tables = new HashSet<>();
      boolean mysql = url.startsWith("jdbc:mysql:");
      if (mysql && (c.getCatalog() == null || c.getCatalog().isEmpty()))
        throw new SQLException("Choose a dedicated MySQL schema.", "Z0001");
      try (ResultSet rows =
          c.getMetaData()
              .getTables(
                  c.getCatalog(),
                  mysql ? null : "public",
                  "%",
                  new String[] {"TABLE", "BASE TABLE", "VIEW"})) {
        while (rows.next()) tables.add(rows.getString("TABLE_NAME").toLowerCase(Locale.ROOT));
      }
      if (tables.isEmpty()) {
        try (InputStream in =
            Objects.requireNonNull(getClass().getResourceAsStream("schema.sql"))) {
          String ddl = new String(in.readAllBytes(), StandardCharsets.UTF_8);
          for (String part : ddl.split(";")) if (!part.isBlank()) sql.execute(part.trim());
        }
      } else if (!tables.contains("zwada_meta")) {
        throw new SQLException(
            "This database already contains unrelated tables. Select a new empty database.",
            "Z0001");
      }
      try (ResultSet rs = sql.executeQuery("SELECT schema_version FROM zwada_meta WHERE id=1")) {
        if (!rs.next() || rs.getInt(1) != 2)
          throw new SQLException(
              "Incomplete or unsupported schema. Select a fresh database.", "Z0001");
      }
    }
  }

  @FunctionalInterface
  interface Unit<T> {
    T apply(Connection c) throws SQLException;
  }

  <T> T tx(Unit<T> work) throws SQLException {
    try (Connection c = open()) {
      c.setAutoCommit(false);
      try {
        T result = work.apply(c);
        c.commit();
        return result;
      } catch (SQLException | RuntimeException | Error e) {
        try {
          c.rollback();
        } catch (SQLException suppressed) {
          e.addSuppressed(suppressed);
        }
        throw e;
      }
    }
  }

  static PreparedStatement bind(PreparedStatement statement, Object... args) throws SQLException {
    try {
      for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
      return statement;
    } catch (SQLException e) {
      statement.close();
      throw e;
    }
  }

  static int update(Connection c, String sql, Object... args) throws SQLException {
    try (PreparedStatement st = bind(c.prepareStatement(sql), args)) {
      return st.executeUpdate();
    }
  }

  static int insert(Connection c, String sql, Object... args) throws SQLException {
    try (PreparedStatement st =
        bind(c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS), args)) {
      st.executeUpdate();
      try (ResultSet keys = st.getGeneratedKeys()) {
        if (!keys.next()) throw new SQLException("Missing generated ID.");
        return keys.getInt(1);
      }
    }
  }

  static void checkVersion(int changed) {
    if (changed != 1)
      throw new IllegalArgumentException(
          "This record changed or was deleted. Refresh and try again.");
  }

  @Override
  public synchronized void close() throws SQLException {
    if (keeper != null) keeper.close();
    keeper = null;
  }
}
