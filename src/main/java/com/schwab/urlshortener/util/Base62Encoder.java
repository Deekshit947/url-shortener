package com.schwab.urlshortener.util;

/**
 * Encodes a non-negative long (a DB sequence id) into a base62 string using
 * [0-9A-Za-z]. Deterministic and collision-free by construction, since it is a bijection
 * over the id space - two different ids can never encode to the same string.
 */
public final class Base62Encoder {

  private static final String ALPHABET =
      "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
  private static final int BASE = ALPHABET.length();

  private Base62Encoder() {}

  public static String encode(long id) {
    if (id < 0) {
      throw new IllegalArgumentException("id must be non-negative, got " + id);
    }
    if (id == 0) {
      return String.valueOf(ALPHABET.charAt(0));
    }
    StringBuilder sb = new StringBuilder();
    long value = id;
    while (value > 0) {
      int remainder = (int) (value % BASE);
      sb.append(ALPHABET.charAt(remainder));
      value /= BASE;
    }
    return sb.reverse().toString();
  }

  public static long decode(String code) {
    long result = 0;
    for (char c : code.toCharArray()) {
      int digit = ALPHABET.indexOf(c);
      if (digit < 0) {
        throw new IllegalArgumentException("Invalid base62 character: " + c);
      }
      result = result * BASE + digit;
    }
    return result;
  }
}
