import org.example.maxicp.RCuSPInstance;
import org.example.maxicp.RCuSPInstanceGenerator;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RCuSPInstanceGeneratorTest {

    @Test
    void generatedDelaysStayPositiveAndAverageTen() {
        RCuSPInstanceGenerator generator = new RCuSPInstanceGenerator();

        for (int n : new int[]{1, 4, 10, 50, 100, 200}) {
            RCuSPInstance instance = generator.generate(n, 42L + n);
            int delaySum = Arrays.stream(instance.delayTimes).sum();

            assertEquals(n * RCuSPInstanceGenerator.TARGET_AVERAGE_DELAY, delaySum,
                    "The delay sum must enforce an exact average of 10");
            assertTrue(Arrays.stream(instance.delayTimes).allMatch(delay -> delay > 0),
                    "All delays must be strictly positive");
            assertTrue(Arrays.stream(instance.delayTimes).allMatch(delay -> delay <= RCuSPInstanceGenerator.D_MAX),
                    "All delays must stay within the configured maximum");
        }
    }

    @Test
    void generatedValuesAlwaysStayInsideConfiguredBounds() {
        RCuSPInstanceGenerator generator = new RCuSPInstanceGenerator();
        for (long seed = 42L; seed < 62L; seed++) {
            RCuSPInstance instance = generator.generate(100, seed);
            assertTrue(Arrays.stream(instance.delayTimes).allMatch(delay ->
                            delay >= RCuSPInstanceGenerator.D_MIN && delay <= RCuSPInstanceGenerator.D_MAX),
                    "All generated delays must stay inside [1, 50]");
        }
    }

    @Test
    void fileParserSupportsCurrentBenchmarkFormatWithoutExplicitOrder() throws IOException {
        Path tempFile = Files.createTempFile("RCuSP_4_7_1", ".txt");
        Files.writeString(tempFile, """
                4
                30
                5 2 4
                6 3 3
                7 4 2
                8 5 1
                """);

        try {
            RCuSPInstance instance = new RCuSPInstance(tempFile.toString());

            assertEquals(4, instance.numberOfTasks);
            assertEquals(30, instance.capacity);
            assertEquals(7, instance.order);
            assertEquals(40, instance.horizon());
            assertTrue(Arrays.equals(new int[]{5, 6, 7, 8}, instance.processingTimes));
            assertTrue(Arrays.equals(new int[]{2, 3, 4, 5}, instance.delayTimes));
            assertTrue(Arrays.equals(new int[]{4, 3, 2, 1}, instance.heights));
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }
}
