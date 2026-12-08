import org.example.maxicp.CAPInstance;
import org.example.maxicp.FlexCumulative;
import org.example.maxicp.RCuSPInstance;
import org.maxicp.cp.CPFactory;
import org.maxicp.cp.engine.constraints.IsLessOrEqual;
import org.maxicp.cp.engine.core.CPBoolVar;
import org.maxicp.cp.engine.core.CPIntVar;
import org.maxicp.cp.engine.core.CPIntervalVar;
import org.maxicp.cp.engine.core.CPSolver;

import java.net.URL;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.maxicp.cp.CPFactory.*;

/**
 * Shared helpers for model-level integration tests.
 */
final class ModelTestSupport {

    private ModelTestSupport() {
    }

    static Path resourcePath(String resource) {
        URL url = ModelTestSupport.class.getClassLoader().getResource(resource);
        assertNotNull(url, "Missing test resource: " + resource);
        try {
            return Path.of(url.toURI());
        } catch (Exception e) {
            throw new IllegalStateException("Cannot resolve test resource path: " + resource, e);
        }
    }

    static RCuSPInstance loadRCuSP(String resource) {
        try {
            return new RCuSPInstance(resourcePath(resource).toString());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load RCuSP resource: " + resource, e);
        }
    }

    static CAPInstance loadCAP(String resource) {
        try {
            return new CAPInstance(resourcePath(resource).toString());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load CAP resource: " + resource, e);
        }
    }

    /**
     * Replays a fixed RCuSP start-time vector and checks robust-feasibility via propagation.
     */
    static void assertRCuSPSolutionFeasible(RCuSPInstance data, int[] starts, int r) {
        assertDoesNotThrow(() -> {
            CPSolver cp = CPFactory.makeSolver();
            CPIntervalVar[] intervals = new CPIntervalVar[data.numberOfTasks];

            for (int i = 0; i < data.numberOfTasks; i++) {
                CPIntervalVar iv = makeIntervalVar(cp);
                iv.setLength(data.processingTimes[i]);
                iv.setPresent();
                iv.setStart(starts[i]);
                intervals[i] = iv;
            }

            cp.post(new FlexCumulative(intervals, data.heights, data.delayTimes, data.capacity, r));
            cp.fixPoint();
        }, () -> "Infeasible RCuSP solution replay: starts=" + Arrays.toString(starts));
    }

    /**
     * Replays a fixed CAP start-time vector and checks that all posted constraints remain feasible.
     */
    static void assertCAPSolutionFeasible(CAPInstance data, int[] starts, int r) {
        assertDoesNotThrow(() -> {
            CPSolver cp = CPFactory.makeSolver();

            CPIntervalVar[] intervals = new CPIntervalVar[data.nbTasks];
            CPIntVar[] ends = new CPIntVar[data.nbTasks];
            CPIntVar[] startsVar = new CPIntVar[data.nbTasks];
            CPIntVar[] cranes = CPFactory.makeIntVarArray(cp, data.nbTasks, 0, data.nbCranes - 1);

            for (int i = 0; i < data.nbTasks; i++) {
                CPIntervalVar interval = makeIntervalVar(cp);
                interval.setLength(data.processingTime[i]);
                interval.setEndMax(data.horizon);
                interval.setPresent();
                interval.setStart(starts[i]);
                startsVar[i] = start(interval);
                ends[i] = end(interval);
                intervals[i] = interval;
            }

            CPIntVar[] delayEnds = makeIntVarArray(data.nbTasks, i -> plus(ends[i], data.delayTimes[i]));

            for (int i = 0; i < data.nbTasks; i++) {
                for (int j = 0; j < data.nbTasks; j++) {
                    if (data.precedence[i][j] == 1) {
                        cp.post(lt(delayEnds[i], startsVar[j]));
                    }
                }
            }

            for (int i = 0; i < data.nbTasks; i++) {
                for (int j = 0; j < data.nbTasks; j++) {
                    if (i != j && data.position[i] < data.position[j]) {
                        CPBoolVar mc1 = makeBoolVar(cp);
                        CPBoolVar mc2 = makeBoolVar(cp);
                        CPBoolVar mc3 = makeBoolVar(cp);
                        CPBoolVar mc4 = makeBoolVar(cp);

                        cp.post(new IsLessOrEqual(mc1, sum(new CPIntVar[]{startsVar[i], minus(ends[j])}),
                                data.transitionTime[i][j] + data.delayTimes[j] - 1));
                        cp.post(new IsLessOrEqual(mc2, sum(new CPIntVar[]{startsVar[j], minus(ends[i])}),
                                data.transitionTime[i][j] + data.delayTimes[i] - 1));
                        cp.post(new IsLessOrEqual(mc3, minus(sum(new CPIntVar[]{mc1, mc2})), -2));
                        cp.post(new IsLessOrEqual(mc4, sum(new CPIntVar[]{cranes[i], minus(cranes[j])}), -1));
                        cp.post(implies(mc3, mc4));
                    }
                }
            }

            for (int i = 0; i < data.nbTasks; i++) {
                for (int j = 0; j < data.nbTasks; j++) {
                    if (i < j && Math.abs(data.position[i] - data.position[j]) <= 2) {
                        CPBoolVar mc5 = makeBoolVar(cp);
                        CPBoolVar mc6 = makeBoolVar(cp);

                        cp.post(new IsLessOrEqual(mc5,
                                minus(sum(new CPIntVar[]{startsVar[i], minus(ends[j])})),
                                -data.delayTimes[j] - 1));
                        cp.post(new IsLessOrEqual(mc6,
                                sum(new CPIntVar[]{minus(startsVar[j]), ends[i]}),
                                -data.delayTimes[i] - 1));
                        cp.post(or(new CPBoolVar[]{mc5, mc6}));
                    }
                }
            }

            cp.post(new FlexCumulative(intervals, data.heights, data.delayTimes, data.nbCranes, r));
            cp.fixPoint();
        }, () -> "Infeasible CAP solution replay: starts=" + Arrays.toString(starts));
    }
}

