package ac.grim.grimac.ml;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MlPersistenceSmokeTest {
    @Test
    void modelRoundTripKeepsPredictions() throws Exception {
        List<MlSample> samples = samples();
        MlModel trained = MlTrainer.train(samples, MlFeatures.NAMES, 40, 1234L);
        assertNotNull(trained);
        assertTrue(trained.valid());
        Path dir = Files.createTempDirectory("grim-ml-test");
        Path file = dir.resolve("model.yml");
        MlModelIO.save(trained, file);
        MlModel loaded = MlModelIO.load(file);
        assertNotNull(loaded);
        assertTrue(loaded.valid());
        assertEquals(MlFeatures.SIZE, loaded.inputSize);
        assertEquals(trained.featureVersion, loaded.featureVersion);
        for (MlSample sample : samples) {
            assertEquals(trained.predictProbability(sample.features()),
                    loaded.predictProbability(sample.features()), 1.0E-9);
        }
        Files.deleteIfExists(file);
        Files.deleteIfExists(dir);
    }

    @Test
    void menuDefaultsAreCreatedAndParsed() throws Exception {
        Path dir = Files.createTempDirectory("grim-ml-menu");
        Path file = dir.resolve("ml.yml");
        MlMenuConfig config = MlMenuConfig.load(file);
        assertNotNull(config);
        assertFalse(config.buttons.isEmpty());
        assertTrue(Files.isRegularFile(file));
        assertTrue(Files.readString(file).contains("profile-title"));
        Files.deleteIfExists(file);
        Files.deleteIfExists(dir);
    }

    private static List<MlSample> samples() {
        Random random = new Random(77);
        List<MlSample> samples = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            boolean cheat = i % 2 == 0;
            double[] features = new double[MlFeatures.SIZE];
            for (int feature = 0; feature < features.length; feature++) {
                features[feature] = random.nextDouble();
            }
            features[MlFeatures.CPS_AVG] = cheat ? 16.0 + random.nextDouble() : 5.0 + random.nextDouble();
            features[MlFeatures.CPS_PEAK] = cheat ? 24.0 + random.nextDouble() : 7.0 + random.nextDouble();
            features[MlFeatures.AIM_YAW_ENTROPY] = cheat ? 0.1 + random.nextDouble() * 0.2 : 0.6 + random.nextDouble() * 0.3;
            features[MlFeatures.ROTATION_GCD_MEAN] = cheat ? 0.0 : random.nextDouble() * 20.0;
            samples.add(new MlSample(System.currentTimeMillis(), "uuid-" + (i % 4), "Player" + i,
                    cheat ? 1 : 0, features));
        }
        return samples;
    }
}
