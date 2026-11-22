import java.util.List;

import org.cloudsimplus.vms.Vm;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class HybridPsoTest {

    static List<TaskSpec> tasks;
    static List<Vm> vms;
    static ScheduleEvaluator.BaselineReference ref;
    static ExperimentRunner.ExperimentConfig cfg;

    @BeforeAll
    static void setUp() throws Exception {
        tasks = DatasetLoader.load(DatasetLoader.resolvePath("wave1/workload_200.csv"));
        vms = DatacenterFactory.buildVms();
        var ev = new ScheduleEvaluator();
        var olb = ev.evaluate(Baselines.runOlb(tasks, vms, ev).mapping(), tasks, vms, ScheduleEvaluator.QueuePolicy.FCFS);
        ref = new ScheduleEvaluator.BaselineReference(olb.makespan(), olb.energyWh(), 0, 0);
        cfg = ExperimentRunner.ExperimentConfig.load(java.nio.file.Path.of("config/params.properties"));
    }

    @Test
    void decodeFloorsAndClamps() {
        assertArrayEquals(new int[]{0, 0, 5, 19, 19}, HybridPso.decode(new double[]{-1.5, 0.2, 5.8, 19.9, 25.0}, 20));
    }

    @Test
    void bothHybridsRespectTheSameFeBudget() {
        for (String a : List.of("HPSO", "PSOHC")) {
            var res = ExperimentRunner.build(a, cfg).schedule(tasks, vms, null, ref, 7);
            assertEquals(tasks.size(), res.mapping().length);
            assertTrue(res.feUsed() <= cfg.feMax(), a + " used " + res.feUsed() + " FE");
            assertTrue(res.feUsed() >= cfg.feMax() - cfg.popSize() - cfg.hcSteps(), a + " wasted budget");
        }
    }

    @Test
    void convergenceIsMonotoneNonIncreasing() {
        for (String a : List.of("HPSO", "PSOHC")) {
            var h = ExperimentRunner.build(a, cfg).schedule(tasks, vms, null, ref, 11).convergenceHistory();
            for (int i = 1; i < h.size(); i++) assertTrue(h.get(i) <= h.get(i - 1) + 1e-12, a + " gBest got worse");
        }
    }

    @Test
    void seedingStartsBetterThanRandomInitialisation() {
        var hpso = ExperimentRunner.build("HPSO", cfg).schedule(tasks, vms, null, ref, 3).convergenceHistory();
        var pshc = ExperimentRunner.build("PSOHC", cfg).schedule(tasks, vms, null, ref, 3).convergenceHistory();
        assertTrue(hpso.get(0) < pshc.get(0), "heuristic seed should beat a random swarm at iteration 0");
    }

    @Test
    void hillClimbingImprovesOverItsOwnStart() {
        var h = ExperimentRunner.build("PSOHC", cfg).schedule(tasks, vms, null, ref, 5).convergenceHistory();
        assertTrue(h.get(h.size() - 1) < h.get(0) * 0.9, "PSO-HC should improve its random start by > 10%");
    }

    @Test
    void sameSeedIsReproducible() {
        var a = ExperimentRunner.build("PSOHC", cfg).schedule(tasks, vms, null, ref, 99);
        var b = ExperimentRunner.build("PSOHC", cfg).schedule(tasks, vms, null, ref, 99);
        assertArrayEquals(a.mapping(), b.mapping());
    }
}
