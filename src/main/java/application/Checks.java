package application;

import java.math.*;
import java.time.LocalDate;

final class Checks {
  private Checks() {}

  static String text(Object input, String label, int limit, boolean required) {
    String s = input == null ? "" : input.toString().strip();
    if (required && s.isBlank()) throw new IllegalArgumentException(label + " is required.");
    if (s.length() > limit)
      throw new IllegalArgumentException(label + " can contain up to " + limit + " characters.");
    return s;
  }

  static int positive(Object input, String label, int max) {
    try {
      int n = Integer.parseInt(text(input, label, 10, true));
      if (n > 0 && n <= max) return n;
    } catch (NumberFormatException ignored) {
    }
    throw new IllegalArgumentException(label + " must be a whole number from 1 to " + max + ".");
  }

  static BigDecimal money(Object input, String label, boolean allowZero) {
    String value = text(input, label, 13, true);
    if (!value.matches("[0-9]{1,10}(\\.[0-9]{1,2})?"))
      throw new IllegalArgumentException(
          label + " needs a non-negative amount with up to two decimals.");
    BigDecimal amount = new BigDecimal(value).setScale(2, RoundingMode.UNNECESSARY);
    if (!allowZero && amount.signum() == 0)
      throw new IllegalArgumentException(label + " must be positive.");
    return amount;
  }

  static String phone(Object input, String label) {
    String value = text(input, label, 24, true).replaceAll("[ ()-]", "");
    if (!value.matches("\\+?[0-9]{6,15}"))
      throw new IllegalArgumentException("Use 6–15 digits with an optional leading +.");
    return value;
  }

  static LocalDate date(Object value, String label) {
    if (value instanceof LocalDate d && d.getYear() >= 1000 && d.getYear() <= 9999) return d;
    throw new IllegalArgumentException("Choose a valid " + label.toLowerCase() + ".");
  }
}
