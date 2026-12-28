package com.xiaofeiwu.autofeeder;

/**
 * Where the claw is, in two languages. The machine's own frame ("model" coordinates, in blocks) is the one it is
 * drawn and moved in: x runs to the player's right from 0 to WIDTH, z runs from the back wall (0) to the front face (DEPTH),
 * whichever way the machine faces in the world. The world frame is the same thing as an offset from the centre of the
 * machine's bottom-front-left block. Pure maths, no Minecraft classes, so the turns can be tested.
 *
 * Facing is 0 north, 1 east, 2 south, 3 west: clockwise, so the right of a facing is the next one.
 */
public final class ClawGeometry {

    /** The machine is this many blocks wide and deep; the play area inside is this high. */
    public static final int WIDTH = 4, DEPTH = 4;
    public static final double CEILING = 3.0;       // height of the ceiling, in blocks above the machine's floor block

    /** Where the claw head may go (centre of the head), in blocks from the left wall / the back wall. */
    public static final double X_MIN = 0.4, X_MAX = WIDTH - 0.4, Z_MIN = 0.4, Z_MAX = DEPTH - 0.85;   // the cabinet takes the front half block
    /** The corner above the prize flap, where the claw takes what it caught. */
    public static final double CHUTE_X = WIDTH - 0.5, CHUTE_Z = Z_MAX;

    private static final int[][] VEC = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}; // north, east, south, west as (x, z)

    private ClawGeometry() {
    }

    /** The offset in the world, from the centre of the origin block, of a point (cx, cz) of the machine's frame. */
    public static double[] toWorldOffset(double cx, double cz, int facing) {
        int[] right = VEC[(facing + 1) & 3];
        int[] inward = VEC[facing & 3];
        double across = cx - 0.5;                 // columns to the right of the origin block's centre
        double depth = (DEPTH - cz) - 0.5;        // blocks in from the front, past the origin block's centre
        return new double[]{right[0] * across + inward[0] * depth, right[1] * across + inward[1] * depth};
    }

    /** The reverse: a world offset from the origin block's centre, as (cx, cz) of the machine's frame. */
    public static double[] fromWorldOffset(double dx, double dz, int facing) {
        int[] right = VEC[(facing + 1) & 3];
        int[] inward = VEC[facing & 3];
        double across = dx * right[0] + dz * right[1];
        double depth = dx * inward[0] + dz * inward[1];
        return new double[]{across + 0.5, DEPTH - (depth + 0.5)};
    }

    public static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Moves {@code cur} towards {@code target} by at most {@code maxStep}, and never past it. */
    public static double stepToward(double cur, double target, double maxStep) {
        double d = target - cur;
        return Math.abs(d) <= maxStep ? target : cur + Math.signum(d) * maxStep;
    }

    public static double distance(double ax, double az, double bx, double bz) {
        return Math.hypot(ax - bx, az - bz);
    }
}
