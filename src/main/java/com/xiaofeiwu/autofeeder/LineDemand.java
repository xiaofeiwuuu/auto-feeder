package com.xiaofeiwu.autofeeder;

/**
 * Making to order: a line keeps a stock of a product between two numbers. Under the lower one it works; at the upper
 * one it takes on nothing new; in between it goes on with whatever it was doing, so that it does not start and stop
 * with every piece. A stock that cannot be read says nothing: the line goes on as it was, it is not taken for empty.
 */
final class LineDemand {

    /** How many products one line can be told to keep. */
    static final int MAX = 4;
    static final int MOST = 99_999;

    private LineDemand() {
    }

    static boolean producing(boolean was, boolean known, int count, int low, int high) {
        if (!known) {
            return was;
        }
        if (count < low) {
            return true;
        }
        if (count >= high) {
            return false;
        }
        return was;
    }

    /** A lower limit that may be nought, and an upper one that is above it. */
    static int low(int low, int high) {
        return Math.max(0, Math.min(Math.min(low, high - 1), MOST - 1));
    }

    static int high(int low, int high) {
        return Math.max(Math.max(1, low + 1), Math.min(high, MOST));
    }
}
