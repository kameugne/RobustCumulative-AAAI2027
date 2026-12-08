import org.example.maxicp.CAPInstance;
import org.example.maxicp.CAPOptimizationModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for {@link CAPOptimizationModel}.
 */
public class CAPOptimizationModelIntegrationTest {

    private static final int Sweep = 0;
    private static final int Profile = 1;
    private static final int R = 1;
    private static final int TIME_LIMIT_SECONDS = 10;

    static Stream<String> instanceResources() {
        return Stream.of(
                "instances/cap/CAP_small_01.txt",
                "instances/cap/CAP_small_02.txt",
                "instances/cap/CAP_small_03.txt",
                "instances/cap/CAP_small_04.txt",
                "instances/cap/CAP_small_05.txt",
                "instances/cap/CAP_small_06.txt",
                "instances/cap/CAP_small_07.txt",
                "instances/cap/CAP_small_08.txt",
                "instances/cap/CAP_small_09.txt",
                "instances/cap/CAP_small_10.txt"
        );
    }

    @Test
    void usesTenInstances() {
        assertEquals(10, instanceResources().count(), "Expected exactly 10 CAP test instances");
    }

    @ParameterizedTest
    @MethodSource("instanceResources")
    void allConfigurationsReturnSameSolution(String resource) {
        CAPInstance data = ModelTestSupport.loadCAP(resource);

        CAPOptimizationModel sweep = new CAPOptimizationModel(data, 1,10.0, Sweep);
        CAPOptimizationModel profile = new CAPOptimizationModel(data, 1,10.0, Profile);

        assertTrue(sweep.status, "Sweep did not complete on " + resource);
        assertTrue(profile.status, "Profile did not complete on " + resource);

        assertEquals(sweep.makespan, profile.makespan,
                "Different makespan on " + resource);
        assertArrayEquals(sweep.solution, profile.solution,
                "Different start-time vectors on " + resource);
    }

    @ParameterizedTest
    @MethodSource("instanceResources")
    void returnedSolutionsSatisfyProblemConstraints(String resource) {
        CAPInstance data = ModelTestSupport.loadCAP(resource);

        CAPOptimizationModel sweep = new CAPOptimizationModel(data, 1,10.0, Sweep);
        CAPOptimizationModel profile = new CAPOptimizationModel(data, 1,10.0, Profile);

        ModelTestSupport.assertCAPSolutionFeasible(data, sweep.solution, R);
        ModelTestSupport.assertCAPSolutionFeasible(data, profile.solution, R);
    }

    @ParameterizedTest
    @MethodSource("instanceResources")
    void propagatorsHaveSameSearchStrengthOnSmallInstances(String resource) {
        CAPInstance data = ModelTestSupport.loadCAP(resource);

        CAPOptimizationModel sweep = new CAPOptimizationModel(data, 1,10.0, Sweep);
        CAPOptimizationModel global = new CAPOptimizationModel(data, 1,10.0, Profile);

        assertEquals(sweep.failures, global.failures,
                "Different number of failures on " + resource);
    }
}
