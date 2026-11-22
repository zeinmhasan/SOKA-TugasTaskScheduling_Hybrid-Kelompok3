import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import org.cloudsimplus.vms.Vm;

/**
 * Heuristic seeding from Barut &amp; Firildak (2025), Algorithm 2 (Eq. 7-8).
 *
 * <pre>
 *   LC   = sum(task length) / sum(VM capacity)     -> "ideal" busy time per VM (seconds)
 *   LD_k = V_k * LC                                -> amount of work (MI) VM k may take
 *   sort tasks by length, largest first
 *   for each task: assign to the first VM whose remaining LD can still hold the task;
 *                  if none can, assign to the VM with the minimum resulting finish time.
 * </pre>
 *
 * Implementation notes (assumptions where the paper is silent):
 *  - VM capacity V_k = vCPU x MIPS (multi-core VMs in our infrastructure).
 *  - The paper compares LD with ET (Eq. 1); we keep LD in MI and subtract the task length,
 *    which is the same test expressed in work instead of time (LD/V_k = LC seconds).
 *  - VMs are scanned largest-capacity first (order is not given in the paper).
 */
public final class LoadCoefficientHeuristic {

    private LoadCoefficientHeuristic() {}

    public static int[] build(List<TaskSpec> tasks, List<Vm> vms) {
        int n = tasks.size();
        int m = vms.size();

        double[] cap = new double[m];
        double capSum = 0.0;
        for (int k = 0; k < m; k++) {
            cap[k] = vms.get(k).getMips() * vms.get(k).getPesNumber();
            capSum += cap[k];
        }
        double lenSum = 0.0;
        for (TaskSpec t : tasks) lenSum += t.length();

        double lc = lenSum / capSum;                // Eq. 7
        double[] ld = new double[m];                // Eq. 8 (remaining MI budget per VM)
        for (int k = 0; k < m; k++) ld[k] = cap[k] * lc;

        Integer[] vmOrder = new Integer[m];
        for (int k = 0; k < m; k++) vmOrder[k] = k;
        Arrays.sort(vmOrder, Comparator.comparingDouble((Integer k) -> -cap[k]).thenComparingInt(k -> k));

        Integer[] taskOrder = new Integer[n];
        for (int j = 0; j < n; j++) taskOrder[j] = j;
        Arrays.sort(taskOrder, Comparator.comparingLong((Integer j) -> -tasks.get(j).length())
                .thenComparingLong(j -> tasks.get(j).id()));

        int[] mapping = new int[n];
        double[] busy = new double[m];              // assigned work / capacity (seconds)
        for (int j : taskOrder) {
            double len = tasks.get(j).length();
            int chosen = -1;
            for (int k : vmOrder) {
                if (ld[k] >= len) { chosen = k; break; }
            }
            if (chosen < 0) {
                // fallback: VM with minimum impact on makespan (earliest resulting finish)
                double best = Double.MAX_VALUE;
                for (int k = 0; k < m; k++) {
                    double f = busy[k] + len / cap[k];
                    if (f < best) { best = f; chosen = k; }
                }
            }
            mapping[j] = chosen;
            ld[chosen] -= len;
            busy[chosen] += len / cap[chosen];
        }
        return mapping;
    }
}
