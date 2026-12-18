package com.auction.auction.config;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Configurable anti-sniping policy.
 * Default: valid bid within the final 30 seconds extends the current end time by 120 seconds.
 */
public final class AntiSnipingPolicy {
    public static final Duration DEFAULT_WINDOW = Duration.ofSeconds(30);
    public static final Duration DEFAULT_EXTENSION = Duration.ofSeconds(120);

    private final Duration extensionWindow;
    private final Duration extensionDuration;

    public AntiSnipingPolicy(Duration extensionWindow, Duration extensionDuration) {
        Objects.requireNonNull(extensionWindow, "extensionWindow");
        Objects.requireNonNull(extensionDuration, "extensionDuration");
        if (extensionWindow.isNegative() || extensionDuration.isNegative()) {
            throw new IllegalArgumentException("Anti-sniping durations must not be negative.");
        }
        if (!extensionWindow.isZero() && extensionDuration.isZero()) {
            throw new IllegalArgumentException("Extension duration must be positive when anti-sniping window is enabled.");
        }
        this.extensionWindow = extensionWindow;
        this.extensionDuration = extensionDuration;
    }

    public static AntiSnipingPolicy defaults() {
        return new AntiSnipingPolicy(DEFAULT_WINDOW, DEFAULT_EXTENSION);
    }

    public static AntiSnipingPolicy ofSeconds(long windowSeconds, long extensionSeconds) {
        return new AntiSnipingPolicy(Duration.ofSeconds(windowSeconds), Duration.ofSeconds(extensionSeconds));
    }

    public static AntiSnipingPolicy disabled() {
        return new AntiSnipingPolicy(Duration.ZERO, Duration.ZERO);
    }

    public boolean shouldExtend(Instant bidTimestamp, Instant currentEndTime) {
        if (extensionWindow.isZero() || extensionDuration.isZero()) {
            return false;
        }
        if (!bidTimestamp.isBefore(currentEndTime)) {
            return false;
        }
        Instant windowStart = currentEndTime.minus(extensionWindow);
        return !bidTimestamp.isBefore(windowStart);
    }

    public Instant computeExtendedEndTime(Instant currentEndTime) {
        return currentEndTime.plus(extensionDuration);
    }

    public Duration getExtensionWindow() {
        return extensionWindow;
    }

    public Duration getExtensionDuration() {
        return extensionDuration;
    }
}
