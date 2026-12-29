package io.github.yumika.fractal;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Optimized numerical hot loop for the YouMeKa Bubble Universe renderer.
 *
 * The ordered recurrence is deliberately kept in Java so the interpreter only
 * crosses the Java interop boundary once per frame instead of 20,666 times.
 * The recurrence, coordinate mapping, and t increment match the Java port.
 */
public final class FractalParticleGenerator {
    public static final int DEFAULT_PARTICLE_COUNT = 20_666;

    private static final double PI = Math.PI;
    private static final double PHI = (1.0 + Math.sqrt(5.0)) * 0.5;
    private static final double PHI_CUBED = PHI * PHI * PHI;
    private static final double T_STEP = 1.0 / 600.0;

    private final int particleCount;
    private final double minX;
    private final double minY;
    private final double daw;
    private final double dah;
    private final double denominator;
    private final FloatBuffer positions;

    private double x;
    private double y;
    private double t = 3.0;

    public FractalParticleGenerator() {
        this(DEFAULT_PARTICLE_COUNT, 0.5, 1.6, 0.28, 0.4375);
    }

    public FractalParticleGenerator(int particleCount,
                                    double minX,
                                    double minY,
                                    double daw,
                                    double dah) {
        if (particleCount <= 0) {
            throw new IllegalArgumentException("particleCount must be positive");
        }
        this.particleCount = particleCount;
        this.minX = minX;
        this.minY = minY;
        this.daw = daw;
        this.dah = dah;
        this.denominator = particleCount * PI;
        this.positions = ByteBuffer
            .allocateDirect(particleCount * 2 * Float.BYTES)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer();
    }

    /**
     * Generate one frame and return sin(t * PHI^3) for shader colorization.
     * The returned FloatBuffer is reused; upload it before calling updateFrame again.
     */
    public double updateFrame() {
        positions.clear();

        final double frameT = t;
        final double huePhase = Math.sin(frameT * PHI_CUBED);
        final double inverseDenominator = 1.0 / denominator;

        double localX = x;
        double localY = y;
        double j = 0.0;

        for (int i = 0; i < particleCount; i++) {
            final double angle = i + localY;
            final double phase = j * inverseDenominator + localX;

            final double u = Math.sin(angle) + Math.sin(phase);
            final double v = Math.cos(angle) + Math.cos(phase);

            localX = u + frameT;
            localY = v + frameT;

            final float vertexX = (float) ((u - minX + 0.5) * daw);
            final float vertexY = (float) ((v - minY + 0.5) * dah + 0.5);
            positions.put(vertexX);
            positions.put(vertexY);

            j += frameT;
        }

        x = localX;
        y = localY;
        t = frameT + T_STEP;
        positions.flip();
        return huePhase;
    }

    /** Reused buffer containing x/y pairs for the most recently generated frame. */
    public FloatBuffer positions() {
        return positions;
    }

    public int particleCount() {
        return particleCount;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public double getT() {
        return t;
    }
}
