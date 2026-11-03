package com.commerce.platform;

import com.commerce.platform.shared.PhoneNumbers;
import org.junit.jupiter.api.Test;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class PhoneNumbersTest {

    @Test
    void commonWritingsNormalizeToTheSameNumber() {
        Stream.of("0532 123 45 67", "+90 532 123 45 67", "532-123-4567", "905321234567", "(0532) 123 45 67", "5321234567")
            .forEach(input -> assertThat(PhoneNumbers.normalize(input)).as(input).contains("+905321234567"));
    }

    @Test
    void landlinesForeignAndGarbageAreRejected() {
        Stream.of("02121234567", "12345", "+905321234", "abc", "+15551234567", "", "05321234567890")
            .forEach(input -> assertThat(PhoneNumbers.normalize(input)).as(input).isEmpty());
        assertThat(PhoneNumbers.normalize(null)).isEmpty();
    }
}
