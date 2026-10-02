package com.xiaofeiwu.autofeeder;

/**
 * Client-side smoothing for the doors. The server only flips the door's state; each client moves what it draws towards
 * the new state at a steady speed, frame by frame, the way a piston is drawn, so nothing has to be sent over the network
 * and it is the same at any frame rate. A door that was out of sight, or has not been drawn for a moment, jumps to
 * where it should be instead of sliding.
 */
final class DoorAnimation {

    private static final long STALE_NANOS = 500_000_000L;

    private float shown = Float.NaN;
    private long lastNanos;

    /**
     * @param target         where it should be
     * @param speedPerSecond how far it moves in a second
     * @return where it is now
     */
    float advance(float target, float speedPerSecond) {
        long now = System.nanoTime();
        if (Float.isNaN(shown) || now - lastNanos > STALE_NANOS) {
            shown = target;
        } else {
            float step = speedPerSecond * (now - lastNanos) / 1.0e9F;
            shown = shown < target ? Math.min(target, shown + step) : Math.max(target, shown - step);
        }
        lastNanos = now;
        return shown;
    }

    /** Slow at both ends, quick in the middle. {@code t} runs from 0 to 1. */
    static float ease(float t) {
        t = Math.max(0.0F, Math.min(1.0F, t));
        return t * t * (3.0F - 2.0F * t);
    }
}
