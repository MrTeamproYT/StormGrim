package ac.grim.grimac.ml;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MlModel {
    public int formatVersion = 1;
    public int featureVersion;
    public int inputSize;
    public int[] layerSizes = new int[0];
    public double[][][] weights = new double[0][][];
    public double[][] biases = new double[0][];
    public double[] mean = new double[0];
    public double[] std = new double[0];
    public String algorithm = "none";
    public String trainedAt = "";
    public long trainedAtMillis;
    public int epochs;
    public int samples;
    public int positives;
    public int negatives;
    public double accuracy;
    public double precision;
    public double recall;
    public double f1;
    public double auc;
    public double logLoss;
    public double threshold = 0.5;
    public List<String> featureNames = new ArrayList<>();

    public boolean valid() {
        if (inputSize <= 0 || layerSizes.length < 2 || weights.length != layerSizes.length - 1 || biases.length != weights.length) {
            return false;
        }
        if (mean.length != inputSize || std.length != inputSize || layerSizes[0] != inputSize || layerSizes[layerSizes.length - 1] != 1) {
            return false;
        }
        for (int layer = 0; layer < weights.length; layer++) {
            if (weights[layer].length != layerSizes[layer + 1] || biases[layer].length != layerSizes[layer + 1]) {
                return false;
            }
            for (int out = 0; out < weights[layer].length; out++) {
                if (weights[layer][out] == null || weights[layer][out].length != layerSizes[layer]) {
                    return false;
                }
            }
        }
        return true;
    }

    public double predictProbability(double[] raw) {
        if (!valid() || raw == null || raw.length != inputSize) {
            return 0.0;
        }
        double[] activation = new double[inputSize];
        for (int i = 0; i < inputSize; i++) {
            double value = raw[i];
            if (!Double.isFinite(value)) {
                value = 0.0;
            } else {
                value = Math.max(-1_000_000.0, Math.min(1_000_000.0, value));
            }
            double scale = std[i] > 1.0E-6 ? std[i] : 1.0;
            activation[i] = (value - mean[i]) / scale;
        }
        for (int layer = 0; layer < weights.length; layer++) {
            boolean output = layer == weights.length - 1;
            double[] next = new double[layerSizes[layer + 1]];
            for (int out = 0; out < next.length; out++) {
                double sum = biases[layer][out];
                double[] row = weights[layer][out];
                for (int in = 0; in < activation.length; in++) {
                    sum += row[in] * activation[in];
                }
                next[out] = output ? sigmoid(sum) : leakyRelu(sum);
            }
            activation = next;
        }
        double probability = activation.length == 0 ? 0.0 : activation[0];
        if (!Double.isFinite(probability)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, probability));
    }

    public double predictScore(double[] raw) {
        return predictProbability(raw) * 100.0;
    }

    public int predictLabel(double[] raw) {
        return predictProbability(raw) >= threshold ? 1 : 0;
    }

    public double[] featureImportance() {
        double[] importance = new double[inputSize];
        if (weights.length == 0 || inputSize == 0) {
            return importance;
        }
        for (double[] row : weights[0]) {
            if (row == null) continue;
            for (int i = 0; i < Math.min(inputSize, row.length); i++) {
                importance[i] += Math.abs(row[i]);
            }
        }
        return importance;
    }

    public String architecture() {
        if (layerSizes.length == 0) return "none";
        StringBuilder builder = new StringBuilder();
        for (int i = 1; i < layerSizes.length - 1; i++) {
            if (builder.length() > 0) builder.append('-');
            builder.append(layerSizes[i]);
        }
        return builder.length() == 0 ? "logistic" : builder.toString();
    }

    public int parameterCount() {
        int count = 0;
        for (int layer = 0; layer < weights.length; layer++) {
            count += biases[layer].length;
            for (double[] row : weights[layer]) {
                count += row.length;
            }
        }
        return count;
    }

    public String scoreLine(double score) {
        return String.format(Locale.ROOT, "%.2f%%", score);
    }

    private static double sigmoid(double value) {
        if (value >= 0.0) {
            double z = Math.exp(-value);
            return 1.0 / (1.0 + z);
        }
        double z = Math.exp(value);
        return z / (1.0 + z);
    }

    public static double leakyRelu(double value) {
        return value > 0.0 ? value : value * 0.01;
    }

    public static double leakyReluDerivative(double value) {
        return value > 0.0 ? 1.0 : 0.01;
    }
}
