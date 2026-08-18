package com.schwab.urlshortener.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class Base62EncoderTest {

  @Test
  void encodeZero_returnsFirstAlphabetChar() {
    assertThat(Base62Encoder.encode(0)).isEqualTo("0");
  }

  @Test
  void encodeThenDecode_roundTrips() {
    for (long id : new long[] {1, 61, 62, 63, 3843, 999999999L, Long.MAX_VALUE}) {
      String encoded = Base62Encoder.encode(id);
      assertThat(Base62Encoder.decode(encoded)).isEqualTo(id);
    }
  }

  @ParameterizedTest
  @ValueSource(longs = {1, 2, 3, 100, 1000, 100000})
  void distinctIds_produceDistinctCodes(long id) {
    // Sanity check on the bijection property: neighboring ids never collide.
    assertThat(Base62Encoder.encode(id)).isNotEqualTo(Base62Encoder.encode(id + 1));
  }

  @Test
  void encodeNegative_throws() {
    assertThatThrownBy(() -> Base62Encoder.encode(-1)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void decodeInvalidCharacter_throws() {
    assertThatThrownBy(() -> Base62Encoder.decode("abc!")).isInstanceOf(IllegalArgumentException.class);
  }
}
