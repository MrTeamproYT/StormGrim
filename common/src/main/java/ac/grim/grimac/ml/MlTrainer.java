package ac.grim.grimac.ml;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.TimeUnit;

public final class MlTrainer {
    private static final int MIN_TRAIN_SAMPLES = 20;
    private static final double L2 = 1.0E-4;
    private static final long TRAIN_BUDGET_NANOS = TimeUnit.SECONDS.toNanos(90);

    private MlTrainer() {
    }

    public static MlModel train(List<MlSample> source, List<String> featureNames, int requestedEpochs, long seed) {
        List<MlSample> samples = new ArrayList<>();
        int inputSize = -1;
        for (MlSample sample : source) {
            if (sample == null || sample.features() == null || sample.features().length == 0) continue;
            if (inputSize < 0) inputSize = sample.features().length;
            if (sample.features().length == inputSize && (sample.label() == 0 || sample.label() == 1)) {
                samples.add(sample);
            }
        }
        if (samples.size() < MIN_TRAIN_SAMPLES) {
            throw new IllegalArgumentException("Need at least " + MIN_TRAIN_SAMPLES + " valid samples");
        }
        int positives = 0;
        for (MlSample sample : samples) positives += sample.cheat() ? 1 : 0;
        int negatives = samples.size() - positives;
        if (positives < 3 || negatives < 3) {
            throw new IllegalArgumentException("Need at least 3 cheat and 3 legit samples");
        }

        int n = samples.size();
        double[] mean = new double[inputSize];
        double[] std = new double[inputSize];
        for (MlSample sample : samples) {
            for (int i = 0; i < inputSize; i++) {
                mean[i] += sample.features()[i];
            }
        }
        for (int i = 0; i < inputSize; i++) mean[i] /= n;
        for (MlSample sample : samples) {
            for (int i = 0; i < inputSize; i++) {
                double delta = sample.features()[i] - mean[i];
                std[i] += delta * delta;
            }
        }
        for (int i = 0; i < inputSize; i++) {
            std[i] = Math.sqrt(std[i] / n);
            if (!Double.isFinite(std[i]) || std[i] < 1.0E-6) std[i] = 1.0;
            if (!Double.isFinite(mean[i])) mean[i] = 0.0;
        }

        double[][] x = new double[n][inputSize];
        int[] y = new int[n];
        for (int row = 0; row < n; row++) {
            MlSample sample = samples.get(row);
            y[row] = sample.cheat() ? 1 : 0;
            for (int i = 0; i < inputSize; i++) {
                x[row][i] = (sample.features()[i] - mean[i]) / std[i];
            }
        }

        Split split = split(x, y, uuidsByRow(samples, n), seed);
        double positiveWeight = Math.min(12.0, n / (2.0 * positives));
        double negativeWeight = Math.min(12.0, n / (2.0 * negatives));

        List<int[]> architectures = new ArrayList<>();
        architectures.add(new int[0]);
        if (n >= 100 && positives >= 8 && negatives >= 8) architectures.add(new int[]{16});
        if (n >= 350 && positives >= 24 && negatives >= 24) architectures.add(new int[]{32, 16});

        long deadline = System.nanoTime() + TRAIN_BUDGET_NANOS;
        Candidate best = null;
        int epochs = Math.max(1, Math.min(1000, requestedEpochs));
        for (int[] architecture : architectures) {
            if (System.nanoTime() >= deadline && best != null) break;
            double learningRate = architecture.length == 0 ? 0.02 : 0.004;
            try {
                Candidate candidate = trainCandidate(inputSize, architecture, split, mean, std, positiveWeight, negativeWeight,
                        epochs, seed + 31L * architecture.length + (architecture.length > 0 ? architecture[0] : 0), learningRate, deadline);
                if (candidate != null && candidate.betterThan(best)) best = candidate;
            } catch (RuntimeException ignored) {
            }
        }
        if (best == null) {
            throw new IllegalStateException("Training failed for every architecture");
        }

        MlModel model = best.model;
        model.featureVersion = 1;
        model.inputSize = inputSize;
        model.mean = mean;
        model.std = std;
        model.algorithm = best.algorithm;
        model.trainedAt = Instant.now().toString();
        model.trainedAtMillis = System.currentTimeMillis();
        model.epochs = best.epoch;
        model.samples = n;
        model.positives = positives;
        model.negatives = negatives;
        model.featureNames = featureNames == null ? new ArrayList<>() : new ArrayList<>(featureNames);
        model.threshold = best.threshold;
        model.accuracy = best.accuracy;
        model.precision = best.precision;
        model.recall = best.recall;
        model.f1 = best.f1;
        model.auc = best.auc;
        model.logLoss = best.logLoss;
        model.groupSplit = split.grouped;
        return model;
    }

    private static Candidate trainCandidate(int inputSize, int[] hidden, Split split, double[] mean, double[] std,
                                            double positiveWeight, double negativeWeight, int epochs, long seed,
                                            double learningRate, long deadline) {
        int[] sizes = new int[hidden.length + 2];
        sizes[0] = inputSize;
        System.arraycopy(hidden, 0, sizes, 1, hidden.length);
        sizes[sizes.length - 1] = 1;

        Random random = new Random(seed);
        int layers = sizes.length - 1;
        double[][][] weights = new double[layers][][];
        double[][] biases = new double[layers][];
        double[][][] mWeights = new double[layers][][];
        double[][] mBiases = new double[layers][];
        double[][][] vWeights = new double[layers][][];
        double[][] vBiases = new double[layers][];
        for (int layer = 0; layer < layers; layer++) {
            int fanIn = sizes[layer];
            int fanOut = sizes[layer + 1];
            weights[layer] = new double[fanOut][fanIn];
            biases[layer] = new double[fanOut];
            mWeights[layer] = new double[fanOut][fanIn];
            mBiases[layer] = new double[fanOut];
            vWeights[layer] = new double[fanOut][fanIn];
            vBiases[layer] = new double[fanOut];
            double limit = Math.sqrt(6.0 / Math.max(1, fanIn + fanOut));
            for (int out = 0; out < fanOut; out++) {
                for (int in = 0; in < fanIn; in++) {
                    weights[layer][out][in] = (random.nextDouble() * 2.0 - 1.0) * limit;
                }
            }
        }

        double[][] trainX = split.trainX;
        int[] trainY = split.trainY;
        double[][] valX = split.valX;
        int[] valY = split.valY;
        int trainSize = trainX.length;
        int batchSize = Math.max(4, Math.min(64, trainSize / 4));
        if (batchSize < 4) batchSize = Math.min(4, Math.max(1, trainSize));
        int[] order = new int[trainSize];
        for (int i = 0; i < trainSize; i++) order[i] = i;

        int step = 0;
        double bestLoss = Double.MAX_VALUE;
        int bestEpoch = 0;
        int patience = 0;
        int patienceLimit = Math.max(8, Math.min(25, epochs / 5));
        double[][][] bestWeights = copy(weights);
        double[][] bestBiases = copy(biases);

        for (int epoch = 1; epoch <= epochs; epoch++) {
            if (System.nanoTime() >= deadline) break;
            shuffle(order, random);
            for (int start = 0; start < trainSize; start += batchSize) {
                int end = Math.min(trainSize, start + batchSize);
                double[][][] gradWeights = new double[layers][][];
                double[][] gradBiases = new double[layers][];
                for (int layer = 0; layer < layers; layer++) {
                    gradWeights[layer] = new double[sizes[layer + 1]][sizes[layer]];
                    gradBiases[layer] = new double[sizes[layer + 1]];
                }
                for (int position = start; position < end; position++) {
                    int index = order[position];
                    double[] input = trainX[index];
                    double target = trainY[index];
                    Forward forward = forward(input, weights, biases, sizes);
                    double sampleWeight = target > 0.5 ? positiveWeight : negativeWeight;
                    double[] delta = new double[]{forward.activations[layers][0] - target};
                    for (int out = 0; out < delta.length; out++) {
                        gradBiases[layers - 1][out] += delta[out] * sampleWeight;
                        for (int in = 0; in < sizes[layers - 1]; in++) {
                            gradWeights[layers - 1][out][in] += delta[out] * sampleWeight * forward.activations[layers - 1][in];
                        }
                    }
                    for (int layer = layers - 1; layer > 0; layer--) {
                        double[] previous = new double[sizes[layer]];
                        for (int in = 0; in < previous.length; in++) {
                            double sum = 0.0;
                            for (int out = 0; out < sizes[layer + 1]; out++) {
                                sum += weights[layer][out][in] * delta[out];
                            }
                            previous[in] = sum * MlModel.leakyReluDerivative(forward.preActivations[layer - 1][in]);
                        }
                        delta = previous;
                        for (int out = 0; out < delta.length; out++) {
                            gradBiases[layer - 1][out] += delta[out] * sampleWeight;
                            for (int in = 0; in < sizes[layer - 1]; in++) {
                                gradWeights[layer - 1][out][in] += delta[out] * sampleWeight * forward.activations[layer - 1][in];
                            }
                        }
                    }
                }
                int batchCount = end - start;
                double beta1 = 0.9;
                double beta2 = 0.999;
                double epsilon = 1.0E-8;
                step++;
                double correction1 = 1.0 - Math.pow(beta1, step);
                double correction2 = 1.0 - Math.pow(beta2, step);
                for (int layer = 0; layer < layers; layer++) {
                    for (int out = 0; out < sizes[layer + 1]; out++) {
                        double gradient = gradBiases[layer][out] / batchCount;
                        mBiases[layer][out] = beta1 * mBiases[layer][out] + (1.0 - beta1) * gradient;
                        vBiases[layer][out] = beta2 * vBiases[layer][out] + (1.0 - beta2) * gradient * gradient;
                        double update = learningRate * (mBiases[layer][out] / correction1)
                                / (Math.sqrt(vBiases[layer][out] / correction2) + epsilon);
                        biases[layer][out] -= update;
                        for (int in = 0; in < sizes[layer]; in++) {
                            gradient = gradWeights[layer][out][in] / batchCount + L2 * weights[layer][out][in];
                            mWeights[layer][out][in] = beta1 * mWeights[layer][out][in] + (1.0 - beta1) * gradient;
                            vWeights[layer][out][in] = beta2 * vWeights[layer][out][in] + (1.0 - beta2) * gradient * gradient;
                            update = learningRate * (mWeights[layer][out][in] / correction1)
                                    / (Math.sqrt(vWeights[layer][out][in] / correction2) + epsilon);
                            weights[layer][out][in] -= update;
                        }
                    }
                }
            }

            double loss = valX.length > 0
                    ? loss(valX, valY, weights, biases, sizes, negativeWeight, positiveWeight)
                    : loss(trainX, trainY, weights, biases, sizes, negativeWeight, positiveWeight);
            if (Double.isFinite(loss) && loss < bestLoss - 1.0E-7) {
                bestLoss = loss;
                bestEpoch = epoch;
                bestWeights = copy(weights);
                bestBiases = copy(biases);
                patience = 0;
            } else {
                patience++;
                if (patience >= patienceLimit) break;
            }
        }

        if (bestEpoch == 0) {
            bestWeights = copy(weights);
            bestBiases = copy(biases);
            bestEpoch = Math.max(1, Math.min(epochs, 1));
        }

        double[][] evaluateX = valX.length > 0 ? valX : trainX;
        int[] evaluateY = valY.length > 0 ? valY : trainY;
        double[] probabilities = predict(evaluateX, bestWeights, bestBiases, sizes);
        double threshold = bestThreshold(evaluateY, probabilities);
        Evaluation evaluation = evaluate(evaluateY, probabilities, threshold);
        MlModel model = new MlModel();
        model.layerSizes = sizes;
        model.weights = bestWeights;
        model.biases = bestBiases;
        model.threshold = threshold;
        model.samples = evaluateY.length;
        Candidate candidate = new Candidate(model, architectureLabel(hidden), bestEpoch, threshold,
                evaluation.accuracy, evaluation.precision, evaluation.recall, evaluation.f1,
                evaluation.auc, evaluation.logLoss);
        if (!Double.isFinite(candidate.auc) || !Double.isFinite(candidate.logLoss)) return null;
        return candidate;
    }

    private static Forward forward(double[] input, double[][][] weights, double[][] biases, int[] sizes) {
        int layers = sizes.length - 1;
        double[][] activations = new double[layers + 1][];
        double[][] preActivations = new double[layers][];
        activations[0] = input;
        for (int layer = 0; layer < layers; layer++) {
            double[] pre = new double[sizes[layer + 1]];
            double[] activated = new double[sizes[layer + 1]];
            boolean output = layer == layers - 1;
            for (int out = 0; out < pre.length; out++) {
                double sum = biases[layer][out];
                for (int in = 0; in < sizes[layer]; in++) {
                    sum += weights[layer][out][in] * activations[layer][in];
                }
                pre[out] = sum;
                activated[out] = output ? sigmoid(sum) : MlModel.leakyRelu(sum);
            }
            preActivations[layer] = pre;
            activations[layer + 1] = activated;
        }
        return new Forward(activations, preActivations);
    }

    private static double[] predict(double[][] rows, double[][][] weights, double[][] biases, int[] sizes) {
        double[] result = new double[rows.length];
        for (int i = 0; i < rows.length; i++) {
            Forward forward = forward(rows[i], weights, biases, sizes);
            result[i] = forward.activations[forward.activations.length - 1][0];
        }
        return result;
    }

    private static double loss(double[][] rows, int[] labels, double[][][] weights, double[][] biases, int[] sizes,
                               double negativeWeight, double positiveWeight) {
        double[] probabilities = predict(rows, weights, biases, sizes);
        double total = 0.0;
        double weightTotal = 0.0;
        for (int i = 0; i < rows.length; i++) {
            double probability = Math.max(1.0E-9, Math.min(1.0 - 1.0E-9, probabilities[i]));
            double weight = labels[i] == 1 ? positiveWeight : negativeWeight;
            total += weight * -(labels[i] * Math.log(probability) + (1 - labels[i]) * Math.log(1.0 - probability));
            weightTotal += weight;
        }
        return weightTotal == 0.0 ? 0.0 : total / weightTotal;
    }

    private static Evaluation evaluate(int[] labels, double[] probabilities, double threshold) {
        int truePositive = 0;
        int falsePositive = 0;
        int trueNegative = 0;
        int falseNegative = 0;
        double logLoss = 0.0;
        for (int i = 0; i < labels.length; i++) {
            double probability = Math.max(1.0E-9, Math.min(1.0 - 1.0E-9, probabilities[i]));
            int predicted = probability >= threshold ? 1 : 0;
            if (labels[i] == 1 && predicted == 1) truePositive++;
            else if (labels[i] == 0 && predicted == 1) falsePositive++;
            else if (labels[i] == 0) trueNegative++;
            else falseNegative++;
            logLoss += -(labels[i] * Math.log(probability) + (1 - labels[i]) * Math.log(1.0 - probability));
        }
        double accuracy = labels.length == 0 ? 0.0 : (truePositive + trueNegative) / (double) labels.length;
        double precision = truePositive + falsePositive == 0 ? 0.0 : truePositive / (double) (truePositive + falsePositive);
        double recall = truePositive + falseNegative == 0 ? 0.0 : truePositive / (double) (truePositive + falseNegative);
        double f1 = precision + recall == 0.0 ? 0.0 : 2.0 * precision * recall / (precision + recall);
        double auc = auc(labels, probabilities);
        return new Evaluation(accuracy, precision, recall, f1, auc, labels.length == 0 ? 0.0 : logLoss / labels.length);
    }

    private static double bestThreshold(int[] labels, double[] probabilities) {
        double best = 0.5;
        double bestF1 = -1.0;
        for (int step = 5; step <= 95; step++) {
            double threshold = step / 100.0;
            Evaluation evaluation = evaluate(labels, probabilities, threshold);
            if (evaluation.f1 > bestF1 + 1.0E-9) {
                bestF1 = evaluation.f1;
                best = threshold;
            }
        }
        return best;
    }

    private static double auc(int[] labels, double[] probabilities) {
        int positives = 0;
        int negatives = 0;
        for (int label : labels) {
            if (label == 1) positives++;
            else negatives++;
        }
        if (positives == 0 || negatives == 0) return 0.5;
        Integer[] order = new Integer[labels.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Double.compare(probabilities[a], probabilities[b]));
        double rankSum = 0.0;
        int index = 0;
        int rank = 1;
        while (index < order.length) {
            int end = index + 1;
            while (end < order.length && Double.compare(probabilities[order[index]], probabilities[order[end]]) == 0) {
                end++;
            }
            double averageRank = (rank + (rank + (end - index) - 1)) / 2.0;
            for (int i = index; i < end; i++) {
                if (labels[order[i]] == 1) rankSum += averageRank;
            }
            rank += end - index;
            index = end;
        }
        return (rankSum - positives * (positives + 1) / 2.0) / (positives * (double) negatives);
    }

    private static Split split(double[][] x, int[] y, String[] uuids, long seed) {
        // Group by UUID so samples from the same player do not leak between train/val.
        // This makes validation closer to "unseen player" behavior and reduces overfit.
        java.util.Map<String, List<Integer>> byUuid = new java.util.LinkedHashMap<>();
        for (int i = 0; i < y.length; i++) {
            String key = uuids != null && i < uuids.length && uuids[i] != null ? uuids[i] : "row-" + i;
            byUuid.computeIfAbsent(key, ignored -> new ArrayList<>()).add(i);
        }
        List<String> groups = new ArrayList<>(byUuid.keySet());
        Collections.shuffle(groups, new Random(seed));

        List<Integer> positiveGroups = new ArrayList<>();
        List<Integer> negativeGroups = new ArrayList<>();
        for (int g = 0; g < groups.size(); g++) {
            List<Integer> rows = byUuid.get(groups.get(g));
            boolean hasPositive = false;
            boolean hasNegative = false;
            for (int row : rows) {
                if (y[row] == 1) hasPositive = true;
                else hasNegative = true;
            }
            if (hasPositive) positiveGroups.add(g);
            if (hasNegative) negativeGroups.add(g);
        }

        boolean canGroupSplit = positiveGroups.size() >= 2 && negativeGroups.size() >= 2 && groups.size() >= 3;
        if (canGroupSplit) {
            boolean[] validation = new boolean[y.length];
            int validationPositives = 0;
            int validationNegatives = 0;
            // Prefer putting whole players into validation.
            for (int idx : positiveGroups) {
                if (validationPositives >= Math.max(1, (int) Math.round(countLabel(y, byUuid.get(groups.get(idx)), 1) + validationPositives * 0.0))) {
                    // no-op; handled below by ratio
                }
            }
            // Simple ratio-based whole-group selection.
            int totalPos = countTotal(y, 1);
            int totalNeg = countTotal(y, 0);
            int targetPos = totalPos >= 8 ? Math.max(1, (int) Math.round(totalPos * 0.2)) : 0;
            int targetNeg = totalNeg >= 8 ? Math.max(1, (int) Math.round(totalNeg * 0.2)) : 0;
            // Select groups that contain positives/negatives until target reached.
            for (int gi : positiveGroups) {
                if (validationPositives >= targetPos) break;
                for (int row : byUuid.get(groups.get(gi))) {
                    if (!validation[row]) {
                        validation[row] = true;
                        if (y[row] == 1) validationPositives++; else validationNegatives++;
                    }
                }
            }
            for (int gi : negativeGroups) {
                if (validationNegatives >= targetNeg) break;
                for (int row : byUuid.get(groups.get(gi))) {
                    if (!validation[row]) {
                        validation[row] = true;
                        if (y[row] == 1) validationPositives++; else validationNegatives++;
                    }
                }
            }

            int trainPos = totalPos - validationPositives;
            int trainNeg = totalNeg - validationNegatives;
            if (validationPositives > 0 && validationNegatives > 0 && trainPos >= 2 && trainNeg >= 2) {
                return buildSplit(x, y, validation, true);
            }
            // fall through to row split when group split is impossible
        }

        List<Integer> positives = new ArrayList<>();
        List<Integer> negatives = new ArrayList<>();
        for (int i = 0; i < y.length; i++) {
            if (y[i] == 1) positives.add(i);
            else negatives.add(i);
        }
        Collections.shuffle(positives, new Random(seed));
        Collections.shuffle(negatives, new Random(seed * 31L + 17L));
        int validationPositives = positives.size() >= 8 ? Math.max(2, (int) Math.round(positives.size() * 0.2)) : 0;
        int validationNegatives = negatives.size() >= 8 ? Math.max(2, (int) Math.round(negatives.size() * 0.2)) : 0;
        int trainCount = positives.size() + negatives.size() - validationPositives - validationNegatives;
        if (trainCount < 6 || positives.size() - validationPositives < 2 || negatives.size() - validationNegatives < 2) {
            return new Split(x, y, new double[0][], new int[0], false);
        }
        boolean[] validation = new boolean[y.length];
        for (int i = 0; i < validationPositives; i++) validation[positives.get(i)] = true;
        for (int i = 0; i < validationNegatives; i++) validation[negatives.get(i)] = true;
        return buildSplit(x, y, validation, false);
    }

    private static Split buildSplit(double[][] x, int[] y, boolean[] validation, boolean grouped) {
        List<double[]> trainRows = new ArrayList<>();
        List<Integer> trainLabels = new ArrayList<>();
        List<double[]> validationRows = new ArrayList<>();
        List<Integer> validationLabels = new ArrayList<>();
        for (int i = 0; i < x.length; i++) {
            if (validation[i]) {
                validationRows.add(x[i]);
                validationLabels.add(y[i]);
            } else {
                trainRows.add(x[i]);
                trainLabels.add(y[i]);
            }
        }
        double[][] trainX = trainRows.toArray(new double[0][]);
        int[] trainY = new int[trainLabels.size()];
        for (int i = 0; i < trainY.length; i++) trainY[i] = trainLabels.get(i);
        double[][] valX = validationRows.toArray(new double[0][]);
        int[] valY = new int[validationLabels.size()];
        for (int i = 0; i < valY.length; i++) valY[i] = validationLabels.get(i);
        return new Split(trainX, trainY, valX, valY, grouped);
    }

    private static String[] uuidsByRow(List<MlSample> samples, int n) {
        String[] uuids = new String[n];
        for (int i = 0; i < n && i < samples.size(); i++) {
            uuids[i] = samples.get(i).uuid();
        }
        return uuids;
    }

    private static int countLabel(int[] y, List<Integer> rows, int label) {
        int count = 0;
        for (int row : rows) if (y[row] == label) count++;
        return count;
    }

    private static int countTotal(int[] y, int label) {
        int count = 0;
        for (int value : y) if (value == label) count++;
        return count;
    }

    private static void shuffle(int[] values, Random random) {
        for (int i = values.length - 1; i > 0; i--) {
            int index = random.nextInt(i + 1);
            int value = values[index];
            values[index] = values[i];
            values[i] = value;
        }
    }

    private static double[][][] copy(double[][][] source) {
        double[][][] copy = new double[source.length][][];
        for (int layer = 0; layer < source.length; layer++) {
            copy[layer] = new double[source[layer].length][];
            for (int out = 0; out < source[layer].length; out++) {
                copy[layer][out] = source[layer][out].clone();
            }
        }
        return copy;
    }

    private static double[][] copy(double[][] source) {
        double[][] copy = new double[source.length][];
        for (int i = 0; i < source.length; i++) copy[i] = source[i].clone();
        return copy;
    }

    private static String architectureLabel(int[] hidden) {
        if (hidden.length == 0) return "logistic";
        return "mlp-" + Arrays.toString(hidden).replace(" ", "").replace("[", "").replace("]", "");
    }

    private static double sigmoid(double value) {
        if (value >= 0.0) {
            double z = Math.exp(-value);
            return 1.0 / (1.0 + z);
        }
        double z = Math.exp(value);
        return z / (1.0 + z);
    }

    public static String formatPercent(double value) {
        return String.format(Locale.ROOT, "%.2f%%", value);
    }

    private record Split(double[][] trainX, int[] trainY, double[][] valX, int[] valY, boolean grouped) {
    }

    private record Forward(double[][] activations, double[][] preActivations) {
    }

    private record Evaluation(double accuracy, double precision, double recall, double f1, double auc, double logLoss) {
    }

    private static final class Candidate {
        private final MlModel model;
        private final String algorithm;
        private final int epoch;
        private final double threshold;
        private final double accuracy;
        private final double precision;
        private final double recall;
        private final double f1;
        private final double auc;
        private final double logLoss;

        private Candidate(MlModel model, String algorithm, int epoch, double threshold, double accuracy,
                          double precision, double recall, double f1, double auc, double logLoss) {
            this.model = model;
            this.algorithm = algorithm;
            this.epoch = epoch;
            this.threshold = threshold;
            this.accuracy = accuracy;
            this.precision = precision;
            this.recall = recall;
            this.f1 = f1;
            this.auc = auc;
            this.logLoss = logLoss;
        }

        private boolean betterThan(Candidate other) {
            if (other == null) return true;
            if (this.auc > other.auc + 1.0E-6) return true;
            if (this.auc < other.auc - 1.0E-6) return false;
            if (this.f1 > other.f1 + 1.0E-6) return true;
            if (this.f1 < other.f1 - 1.0E-6) return false;
            return this.logLoss < other.logLoss;
        }
    }
}
