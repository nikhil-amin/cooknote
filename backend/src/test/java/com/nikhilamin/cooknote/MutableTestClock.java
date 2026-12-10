package com.nikhilamin.cooknote;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Provides a {@link Clock} that tests can move forward. It follows real time plus an offset, so
 * time still passes normally between steps.
 */
@TestConfiguration(proxyBeanMethods = false)
public class MutableTestClock {

    @Bean
    @Primary
    MutableClock mutableTestClock() {
        return new MutableClock();
    }

    public static final class MutableClock extends Clock {

        private final AtomicReference<Duration> offset = new AtomicReference<>(Duration.ZERO);

        public void advance(Duration amount) {
            offset.accumulateAndGet(amount, Duration::plus);
        }

        public void reset() {
            offset.set(Duration.ZERO);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException("MutableClock is always UTC");
        }

        @Override
        public Instant instant() {
            return Instant.now().plus(offset.get());
        }
    }
}
