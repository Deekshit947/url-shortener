package com.schwab.urlshortener.exception;

public class CustomCodeTakenException extends RuntimeException {
  public CustomCodeTakenException(String code) {
    super("Custom short code is already taken: " + code);
  }
}
