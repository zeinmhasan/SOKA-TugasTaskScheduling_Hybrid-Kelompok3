import java.util.ArrayList;
import java.util.List;

import org.cloudsimplus.vms.Vm;
import org.cloudsimplus.vms.VmSimple;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

public class LoadCoefficientHeuristicTest {

    /** The 10-task / 3-VM toy example shown in the presentation. */
    @Test
    void toyExampleMatchesHandCalculation() {
        long[] len = {9000, 4000, 7000, 3000, 8000, 2000, 6000, 5000, 1000, 4500};
        List<TaskSpec> tasks = new ArrayList<>();
        for (int i = 0; i < len.length; i++) {
            tasks.add(new TaskSpec(i, len[i], 0, 0, 0.0, 1e9, 1, 0.05, ""));
        }
        List<Vm> vms = List.of(new VmSimple(1000, 1), new VmSimple(1500, 1), new VmSimple(2500, 1));

        int[] map = LoadCoefficientHeuristic.build(tasks, vms);
        // LC = 49500 / 5000 = 9.9 s ; LD = [9900, 14850, 24750] MI
        // T1,T5,T3 -> VM3 | T7,T8,T4 -> VM2 | T10,T2 -> VM1 | T6 fallback -> VM3 | T9 -> VM1
        assertArrayEquals(new int[]{2, 0, 2, 1, 2, 2, 1, 1, 0, 0}, map);

        double[] busy = new double[3];
        for (int j = 0; j < map.length; j++) busy[map[j]] += (double) len[j] / vms.get(map[j]).getMips();
        double makespan = Math.max(busy[0], Math.max(busy[1], busy[2]));
        assertEquals(10.4, makespan, 1e-9);
    }

    @Test
    void realWorkloadIsBalancedComparedToOlb() throws Exception {
        List<TaskSpec> tasks = DatasetLoader.load(DatasetLoader.resolvePath("wave1/workload_500.csv"));
        List<Vm> vms = DatacenterFactory.buildVms();
        ScheduleEvaluator ev = new ScheduleEvaluator();
        int[] map = LoadCoefficientHeuristic.build(tasks, vms);
        double lc = ev.evaluate(map, tasks, vms, ScheduleEvaluator.QueuePolicy.FCFS).makespan();
        double olb = Baselines.runOlb(tasks, vms, ev).fitness();
        assertTrue(lc < olb, "LC heuristic (" + lc + ") should beat OLB (" + olb + ")");
    }
}
