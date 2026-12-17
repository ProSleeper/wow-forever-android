package com.winlator.alsaserver;

import java.util.ArrayList;

/**
 * Listens for the BuffQuit add-on's quit signal "BQ1" in the game's sound (see the add-on's docs/SIGNAL.md).
 *
 * A straight port of {@code Detector} in the add-on's {@code tools/bqsignal.py}; every number here must match
 * that file. The signal is pure tones A = 1850 Hz and B = 2750 Hz alternating in 120 ms pieces, A B A B A B,
 * repeated every 2 seconds while both buffs are up.
 *
 * <ol>
 *   <li>Every 10 ms block (rate/100 samples) is named 'A', 'B' or '-': loud enough (RMS >= 0.003) and the
 *       Goertzel power of one tone holds >= 35% of the block's energy.</li>
 *   <li>A run of 6..18 blocks of one name, different from the previous piece, is a piece; more than 3 quiet
 *       blocks after a piece start over. 5 alternating pieces in a row are one signal.</li>
 *   <li>Two signals within 8 seconds mean quit. One alone never does, so a stray sound can't close the game.</li>
 * </ol>
 *
 * Not thread-safe: feed it from one thread.
 */
public final class BuffSignalDetector {
    static final double FA = 1850.0, FB = 2750.0;
    static final int BLOCK_PER_SEC = 100;
    static final double MIN_RMS = 0.003;
    static final double MIN_RATIO = 0.35;
    static final int SEG_MIN = 6, SEG_MAX = 18;
    static final int GAP_MAX = 3;
    static final int NEED_SEGS = 5;
    static final int CONFIRM_COUNT = 2;
    static final double CONFIRM_SEC = 8.0;

    private static final char NONE = 0;

    public final int rate;
    private final int n;
    private final double kA, kB;
    private final double[] buf;
    private int fill = 0;
    private double t = 0.0;        // seconds processed so far
    private char cur = '-';        // name of the current run of blocks
    private int run = 0;           // how many blocks that run has
    private int gap = 0;           // quiet blocks since the last piece
    private char lastSeg = NONE;   // name of the last piece
    private int segs = 0;          // alternating pieces in a row
    private final ArrayList<Double> hits = new ArrayList<>(); // times signals were heard
    private int signals = 0;

    public BuffSignalDetector(int rate) {
        if (rate < BLOCK_PER_SEC) throw new IllegalArgumentException("sample rate " + rate);
        this.rate = rate;
        this.n = rate / BLOCK_PER_SEC;
        this.kA = 2 * Math.cos(2 * Math.PI * FA / rate);
        this.kB = 2 * Math.cos(2 * Math.PI * FB / rate);
        this.buf = new double[n];
    }

    /** How many single signals have been heard so far. */
    public int signals() {
        return signals;
    }

    /** Seconds of sound processed so far. */
    public double seconds() {
        return t;
    }

    /** Feeds {@code len} mono samples (-1..1) from {@code off}. Returns true once the game should quit. */
    public boolean feed(float[] x, int off, int len) {
        boolean fire = false;
        for (int i = off; i < off + len; i++) {
            buf[fill++] = x[i];
            if (fill == n) {
                fill = 0;
                if (block()) fire = true;
            }
        }
        return fire;
    }

    public boolean feed(float[] x) {
        return feed(x, 0, x.length);
    }

    private static double goertzelPower(double[] x, double k) {
        double s1 = 0, s2 = 0;
        for (double v : x) {
            double s0 = v + k * s1 - s2;
            s2 = s1;
            s1 = s0;
        }
        return s1 * s1 + s2 * s2 - k * s1 * s2; // |X|^2
    }

    char label(double[] x) {
        double e = 0;
        for (double v : x) e += v * v;
        if (e <= 0 || Math.sqrt(e / x.length) < MIN_RMS) return '-';
        double ra = 2 * goertzelPower(x, kA) / (x.length * e);
        double rb = 2 * goertzelPower(x, kB) / (x.length * e);
        if (ra >= MIN_RATIO && ra > rb) return 'A';
        if (rb >= MIN_RATIO) return 'B';
        return '-';
    }

    /** Ends the current run of same-named blocks. */
    private void endRun() {
        if (cur == 'A' || cur == 'B') {
            if (SEG_MIN <= run && run <= SEG_MAX && cur != lastSeg) {
                segs = lastSeg != NONE ? segs + 1 : 1;
                lastSeg = cur;
                gap = 0;
                if (segs >= NEED_SEGS) signal();
            } else {
                reset();
            }
        }
    }

    private void reset() {
        lastSeg = NONE;
        segs = 0;
        gap = 0;
    }

    private void signal() {
        signals++;
        reset();
        hits.removeIf(h -> t - h > CONFIRM_SEC);
        hits.add(t);
    }

    private boolean block() {
        char lab = label(buf);
        t += 1.0 / BLOCK_PER_SEC;
        if (lab == cur) {
            run++;
        } else {
            endRun();
            cur = lab;
            run = 1;
        }
        if (lab == '-' && lastSeg != NONE) {
            gap++;
            if (gap > GAP_MAX) reset();
        }
        return hits.size() >= CONFIRM_COUNT;
    }
}
