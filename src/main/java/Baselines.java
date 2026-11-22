import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.cloudsimplus.vms.Vm;

/**
 * OLB (Opportunistic Load Balancing) reference schedule.
 * It is NOT one of the compared algorithms: its makespan and energy are only used as the
 * normalisation constants M0 and E0 of the fitness function shared by both hybrids.
 */
public class Baselines {

    public static Scheduler.ScheduleResult runOlb(List<TaskSpec> tasks, List<Vm> vms, ScheduleEvaluator evaluator) {
        long start = System.currentTimeMillis();
        int n = tasks.size();
        int m = vms.size();

        int[] mapping = new int[n];
        double[][] slotFree = new double[m][];
        for (int i = 0; i < m; i++) {
            slotFree[i] = new double[(int) vms.get(i).getPesNumber()];
        }

        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        Arrays.sort(order, Comparator.comparingDouble((Integer idx) -> tasks.get(idx).arrival())
                .thenComparingLong(idx -> tasks.get(idx).id()));

        for (int taskIdx : order) {
            TaskSpec t = tasks.get(taskIdx);
            int bestVm = 0, bestSlot = 0;
            double earliestStart = Double.MAX_VALUE;
            for (int i = 0; i < m; i++) {
                int cores = (int) vms.get(i).getPesNumber();
                for (int s = 0; s < cores; s++) {
                    double avail = Math.max(t.arrival(), slotFree[i][s]);
                    if (avail < earliestStart) {
                        earliestStart = avail;
                        bestVm = i;
                        bestSlot = s;
                    }
                }
            }
            mapping[taskIdx] = bestVm;
            slotFree[bestVm][bestSlot] = earliestStart + t.length() / vms.get(bestVm).getMips();
        }

        var res = evaluator.evaluate(mapping, tasks, vms, ScheduleEvaluator.QueuePolicy.FCFS);
        long elapsed = System.currentTimeMillis() - start;
        return new Scheduler.ScheduleResult(mapping, res.dispatchTimes(), res.makespan(), elapsed, 1,
                Collections.singletonList(res.makespan()));
    }
}
