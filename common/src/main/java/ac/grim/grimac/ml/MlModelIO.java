package ac.grim.grimac.ml;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class MlModelIO {
    private MlModelIO() {
    }

    public static void save(MlModel model, Path file) throws IOException {
        if (model == null) throw new IOException("model is null");
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("format-version", model.formatVersion);
        root.put("feature-version", model.featureVersion);
        root.put("input-size", model.inputSize);
        root.put("layer-sizes", toList(model.layerSizes));
        root.put("weights", weights(model.weights));
        root.put("biases", matrix(model.biases));
        root.put("mean", toList(model.mean));
        root.put("std", toList(model.std));
        root.put("algorithm", model.algorithm);
        root.put("trained-at", model.trainedAt);
        root.put("trained-at-millis", model.trainedAtMillis);
        root.put("epochs", model.epochs);
        root.put("samples", model.samples);
        root.put("positives", model.positives);
        root.put("negatives", model.negatives);
        root.put("accuracy", model.accuracy);
        root.put("precision", model.precision);
        root.put("recall", model.recall);
        root.put("f1", model.f1);
        root.put("auc", model.auc);
        root.put("log-loss", model.logLoss);
        root.put("threshold", model.threshold);
        root.put("group-split", model.groupSplit);
        root.put("feature-names", new ArrayList<>(model.featureNames));

        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setPrettyFlow(true);
        options.setIndent(2);
        String text = new Yaml(options).dump(root);

        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, text, StandardCharsets.UTF_8);
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ignored) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static MlModel load(Path file) throws IOException {
        if (file == null || !Files.isRegularFile(file)) return null;
        Object parsed;
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            parsed = new Yaml(new SafeConstructor(new LoaderOptions())).load(reader);
        }
        if (!(parsed instanceof Map<?, ?> map)) return null;

        MlModel model = new MlModel();
        model.formatVersion = integer(map.get("format-version"), 1);
        model.featureVersion = integer(map.get("feature-version"), 0);
        model.inputSize = integer(map.get("input-size"), 0);
        model.layerSizes = integers(map.get("layer-sizes"));
        model.weights = weights(map.get("weights"));
        model.biases = matrix(map.get("biases"));
        model.mean = doubles(map.get("mean"));
        model.std = doubles(map.get("std"));
        model.algorithm = string(map.get("algorithm"), "none");
        model.trainedAt = string(map.get("trained-at"), "");
        model.trainedAtMillis = longValue(map.get("trained-at-millis"), 0L);
        model.epochs = integer(map.get("epochs"), 0);
        model.samples = integer(map.get("samples"), 0);
        model.positives = integer(map.get("positives"), 0);
        model.negatives = integer(map.get("negatives"), 0);
        model.accuracy = decimal(map.get("accuracy"), 0.0);
        model.precision = decimal(map.get("precision"), 0.0);
        model.recall = decimal(map.get("recall"), 0.0);
        model.f1 = decimal(map.get("f1"), 0.0);
        model.auc = decimal(map.get("auc"), 0.0);
        model.logLoss = decimal(map.get("log-loss"), 0.0);
        model.threshold = decimal(map.get("threshold"), 0.5);
        model.groupSplit = map.containsKey("group-split") ? Boolean.TRUE.equals(map.get("group-split")) : true;
        model.featureNames = strings(map.get("feature-names"));
        if (!model.valid()) return null;
        if (model.inputSize != MlFeatures.SIZE || model.featureVersion != MlFeatures.VERSION) return null;
        return model;
    }

    private static List<Object> weights(double[][][] source) {
        List<Object> layers = new ArrayList<>();
        if (source == null) return layers;
        for (double[][] layer : source) layers.add(matrix(layer));
        return layers;
    }

    private static List<Object> matrix(double[][] source) {
        List<Object> rows = new ArrayList<>();
        if (source == null) return rows;
        for (double[] row : source) rows.add(toList(row));
        return rows;
    }

    private static List<Object> toList(int[] source) {
        List<Object> values = new ArrayList<>();
        if (source == null) return values;
        for (int value : source) values.add(value);
        return values;
    }

    private static List<Object> toList(double[] source) {
        List<Object> values = new ArrayList<>();
        if (source == null) return values;
        for (double value : source) values.add(value);
        return values;
    }

    private static int[] integers(Object value) {
        List<?> list = list(value);
        int[] out = new int[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = integer(list.get(i), 0);
        return out;
    }

    private static double[] doubles(Object value) {
        List<?> list = list(value);
        double[] out = new double[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = decimal(list.get(i), 0.0);
        return out;
    }

    private static double[][] matrix(Object value) {
        List<?> rows = list(value);
        double[][] out = new double[rows.size()][];
        for (int i = 0; i < out.length; i++) out[i] = doubles(rows.get(i));
        return out;
    }

    private static double[][][] weights(Object value) {
        List<?> layers = list(value);
        double[][][] out = new double[layers.size()][][];
        for (int i = 0; i < out.length; i++) out[i] = matrix(layers.get(i));
        return out;
    }

    private static List<String> strings(Object value) {
        List<?> list = list(value);
        List<String> out = new ArrayList<>(list.size());
        for (Object item : list) out.add(String.valueOf(item));
        return out;
    }

    private static List<?> list(Object value) {
        return value instanceof List<?> list ? list : List.of();
    }

    private static int integer(Object value, int fallback) {
        if (value instanceof Number number) return number.intValue();
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static long longValue(Object value, long fallback) {
        if (value instanceof Number number) return number.longValue();
        if (value instanceof String text) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static double decimal(Object value, double fallback) {
        if (value instanceof Number number) return number.doubleValue();
        if (value instanceof String text) {
            try {
                return Double.parseDouble(text.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static String string(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }
}
