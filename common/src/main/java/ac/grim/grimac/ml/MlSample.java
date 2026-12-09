package ac.grim.grimac.ml;

import java.util.Arrays;

public record MlSample(long time, String uuid, String name, int label, double[] features) {
    public MlSample {
        features = features == null ? new double[0] : features.clone();
        for (int i = 0; i < features.length; i++) {
            if (!Double.isFinite(features[i])) {
                features[i] = 0.0;
            } else {
                features[i] = Math.max(-1_000_000.0, Math.min(1_000_000.0, features[i]));
            }
        }
    }

    public boolean cheat() {
        return label == 1;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof MlSample sample)) return false;
        return time == sample.time
                && label == sample.label
                && java.util.Objects.equals(uuid, sample.uuid)
                && java.util.Objects.equals(name, sample.name)
                && Arrays.equals(features, sample.features);
    }

    @Override
    public int hashCode() {
        int result = java.util.Objects.hash(time, uuid, name, label);
        result = 31 * result + Arrays.hashCode(features);
        return result;
    }

    @Override
    public String toString() {
        return "MlSample{" + uuid + ", " + name + ", label=" + label + ", features=" + features.length + "}";
    }
}
