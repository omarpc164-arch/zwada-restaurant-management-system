package application;

import static application.DBConnection.*;

import java.security.*;
import java.sql.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class Accounts {
  record User(String name, boolean admin) {
    void requireAdmin() {
      if (!admin) throw new IllegalArgumentException("Administrator access required.");
    }
  }

  private final DBConnection db;
  private static final int ITERATIONS = 600_000;
  private static final SecureRandom RANDOM = new SecureRandom();

  Accounts(DBConnection db) {
    this.db = db;
  }

  boolean firstRun() throws SQLException {
    return db.tx(Accounts::empty);
  }

  private static boolean empty(Connection c) throws SQLException {
    try (Statement st = c.createStatement();
        ResultSet rs = st.executeQuery("SELECT id FROM app_user LIMIT 1")) {
      return !rs.next();
    }
  }

  private static byte[] derive(String password, byte[] salt, int iterations) {
    PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, 256);
    try {
      return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Password storage not available.", e);
    } finally {
      spec.clearPassword();
    }
  }

  private static String normalize(String name) {
    String value = name.strip().toLowerCase(Locale.ROOT);
    if (!value.matches("[\\p{L}\\p{N}_.@-]{3,50}"))
      throw new IllegalArgumentException("Use 3–50 letters, numbers or . _ @ - for the username.");
    return value;
  }

  User bootstrap(String username, String password) throws SQLException {
    return create(null, username, password, true);
  }

  User create(User actor, String username, String password, boolean admin) throws SQLException {
    String key = normalize(username);
    if (password.length() < 8 || password.length() > 128 || password.isBlank())
      throw new IllegalArgumentException("Use a password of 8–128 characters.");
    if (actor != null) actor.requireAdmin();
    byte[] salt = new byte[16];
    RANDOM.nextBytes(salt);
    byte[] hash = derive(password, salt, ITERATIONS);
    return db.tx(
        c -> {
          try (Statement st = c.createStatement();
              ResultSet row = st.executeQuery("SELECT id FROM zwada_meta WHERE id=1 FOR UPDATE")) {
            if (!row.next()) throw new SQLException("Missing configuration.");
          }
          if (actor == null && (!admin || !empty(c)))
            throw new IllegalArgumentException(
                "Setup already completed. Reopen the app to sign in.");
          update(
              c,
              "INSERT INTO app_user(username,salt,password_hash,iterations,is_admin)"
                  + " VALUES(?,?,?,?,?)",
              key,
              salt,
              hash,
              ITERATIONS,
              admin);
          return new User(key, admin);
        });
  }

  User login(String username, String password) throws SQLException {
    String key = normalize(username);
    return db.tx(
        c -> {
          try (PreparedStatement p =
                  bind(c.prepareStatement("SELECT * FROM app_user WHERE username=?"), key);
              ResultSet rs = p.executeQuery()) {
            if (rs.next()
                && MessageDigest.isEqual(
                    rs.getBytes("password_hash"),
                    derive(password, rs.getBytes("salt"), rs.getInt("iterations"))))
              return new User(key, rs.getBoolean("is_admin"));
            throw new IllegalArgumentException("Incorrect username or password.");
          }
        });
  }
}
