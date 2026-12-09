package ac.grim.grimac.ml;

final class MlEwma {
    private final double alpha;
    private double value;
    private boolean initialized;

    MlEwma(double alpha) {
        this.alpha = clamp(alpha);
    }

    double update(double sample) {
        if (!Double.isFinite(sample)) {
            return value;
        }
        if (!initialized) {
            value = sample;
            initialized = true;
            return value;
        }
        value += alpha * (sample - value);
        return value;
    }

    double value() {
        return value;
    }

    void reset() {
        value = 0.0;
        initialized = false;
    }

    private static double clamp(double value) {
        if (value < 0.0) return 0.0;
        if (value > 1.0) return 1.0;
        return value;
    }
}
