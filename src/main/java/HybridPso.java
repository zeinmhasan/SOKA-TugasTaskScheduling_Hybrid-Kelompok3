import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.cloudsimplus.vms.Vm;

/**
 * One PSO core, two hybridisation hooks. Encoding, velocity update, fitness and FE budget
 * are identical for both hybrids, so any difference in the results comes only from the hook
 * that is switched on.
 *
 * <ul>
 *   <li><b>H-PSO</b> (Barut &amp; Firildak, 2025): heuristic seeding of the initial swarm
 *       with {@link LoadCoefficientHeuristic}. {@code seedFraction} of the particles start
 *       from the heuristic schedule (particle 0 exactly, the others with a few tasks
 *       perturbed); the rest stay random to keep diversity.</li>
 *   <li><b>PSO-HC</b> (Dordaie &amp; Navimipour, 2018): after each PSO iteration, hill
 *       climbing is applied to gBest. A neighbour moves one task from the bottleneck VM
 *       (latest finish) to another VM; a neighbour is accepted only if fitness improves.
 *       The HC evaluations are counted in the same FE budget.</li>
 * </ul>
 */
public class HybridPso implements Scheduler {

    public enum Seeding { RANDOM, HEURISTIC }

    private final int popSize;
    private final int feMax;
    private final double wMax, wMin, c1, c2, vMax;
    private final FitnessFunction fitnessFunc;
    private final ScheduleEvaluator.QueuePolicy queuePolicy;
    private final Seeding seeding;
    private final double seedFraction;
    private final double seedPerturb;
    private final int hcSteps;

    /** Optional detailed trace for the presentation (null = off). */
    private List<String> trace;

    public HybridPso(int popSize, int feMax, double wMax, double wMin, double c1, double c2, double vMax,
                     FitnessFunction fitnessFunc, ScheduleEvaluator.QueuePolicy queuePolicy,
                     Seeding seeding, double seedFraction, double seedPerturb, int hcSteps) {
        this.popSize = popSize;
        this.feMax = feMax;
        this.wMax = wMax;
        this.wMin = wMin;
        this.c1 = c1;
        this.c2 = c2;
        this.vMax = vMax;
        this.fitnessFunc = fitnessFunc;
        this.queuePolicy = queuePolicy;
        this.seeding = seeding;
        this.seedFraction = seedFraction;
        this.seedPerturb = seedPerturb;
        this.hcSteps = hcSteps;
    }

    /** Continuous position -> VM index (floor, clamped to [0, m-1]). */
    public static int[] decode(double[] pos, int m) {
        int[] out = new int[pos.length];
        for (int k = 0; k < pos.length; k++) out[k] = Math.max(0, Math.min(m - 1, (int) Math.floor(pos[k])));
        return out;
    }

    public void enableTrace(List<String> sink) { this.trace = sink; }

    private int fe;
    private ScheduleEvaluator evaluator;

    private double eval(int[] mapping, List<TaskSpec> tasks, List<Vm> vms,
                        ScheduleEvaluator.BaselineReference ref, ScheduleEvaluator.EvaluationResult[] out) {
        var r = evaluator.evaluate(mapping, tasks, vms, queuePolicy);
        fe++;
        if (out != null) out[0] = r;
        return fitnessFunc.evaluate(r, ref, vms.size());
    }

    @Override
    public ScheduleResult schedule(List<TaskSpec> tasks, List<Vm> vms, DatacenterFactory.Infrastructure infra,
                                   ScheduleEvaluator.BaselineReference ref, long seed) {
        long t0 = System.currentTimeMillis();
        int n = tasks.size();
        int m = vms.size();
        Random rng = new Random(seed);
        evaluator = new ScheduleEvaluator();
        fe = 0;

        int perIter = popSize + hcSteps;
        int maxIter = Math.max(1, (feMax - popSize) / perIter);

        double[][] x = new double[popSize][n];
        double[][] v = new double[popSize][n];
        double[][] pbest = new double[popSize][n];
        double[] pbestFit = new double[popSize];
        double[] gbest = new double[n];
        double gbestFit = Double.MAX_VALUE;
        int[] gbestMap = new int[n];
        double[] gbestDispatch = new double[n];
        ScheduleEvaluator.EvaluationResult[] holder = new ScheduleEvaluator.EvaluationResult[1];
        ScheduleEvaluator.EvaluationResult gbestEval = null;
        List<Double> conv = new ArrayList<>();

        int[] heur = seeding == Seeding.HEURISTIC ? LoadCoefficientHeuristic.build(tasks, vms) : null;
        int seeded = heur == null ? 0 : Math.max(1, (int) Math.round(seedFraction * popSize));

        // ---- initial swarm ----
        for (int i = 0; i < popSize; i++) {
            for (int k = 0; k < n; k++) {
                if (i < seeded) {
                    int vm = heur[k];
                    if (i > 0 && rng.nextDouble() < seedPerturb) vm = rng.nextInt(m);
                    x[i][k] = vm + rng.nextDouble() * 0.999;   // stays inside the same VM cell
                } else {
                    x[i][k] = rng.nextDouble() * m;
                }
                v[i][k] = (rng.nextDouble() * 2.0 - 1.0) * vMax;
            }
            pbest[i] = x[i].clone();
            int[] map = decode(x[i], m);
            double f = eval(map, tasks, vms, ref, holder);
            pbestFit[i] = f;
            if (f < gbestFit) {
                gbestFit = f; gbest = x[i].clone(); gbestMap = map; gbestEval = holder[0];
                gbestDispatch = holder[0].dispatchTimes().clone();
            }
        }
        conv.add(gbestFit);
        log("init", 0, gbestFit, seeded);

        // ---- main loop ----
        for (int it = 0; it < maxIter && fe < feMax; it++) {
            double w = wMax - (wMax - wMin) * ((double) it / maxIter);
            for (int i = 0; i < popSize && fe < feMax; i++) {
                for (int k = 0; k < n; k++) {
                    double r1 = rng.nextDouble(), r2 = rng.nextDouble();
                    v[i][k] = w * v[i][k] + c1 * r1 * (pbest[i][k] - x[i][k]) + c2 * r2 * (gbest[k] - x[i][k]);
                    if (v[i][k] > vMax) v[i][k] = vMax; else if (v[i][k] < -vMax) v[i][k] = -vMax;
                    x[i][k] += v[i][k];
                    if (x[i][k] < 0) x[i][k] = 0.0; else if (x[i][k] >= m) x[i][k] = m - 1e-6;
                }
                int[] map = decode(x[i], m);
                double f = eval(map, tasks, vms, ref, holder);
                if (f < pbestFit[i]) { pbestFit[i] = f; pbest[i] = x[i].clone(); }
                if (f < gbestFit) {
                    gbestFit = f; gbest = x[i].clone(); gbestMap = map; gbestEval = holder[0];
                    gbestDispatch = holder[0].dispatchTimes().clone();
                }
            }

            // ---- hill climbing on gBest (PSO-HC) ----
            if (hcSteps > 0) {
                int accepted = 0;
                for (int s = 0; s < hcSteps && fe < feMax; s++) {
                    int[] cand = gbestMap.clone();
                    int bottleneck = bottleneckVm(gbestEval, gbestMap, m);
                    int task = randomTaskOn(cand, bottleneck, rng);
                    if (task < 0) task = rng.nextInt(n);
                    int target = rng.nextDouble() < 0.5
                            ? leastLoadedVm(gbestEval, gbestMap, vms, bottleneck)
                            : rng.nextInt(m);
                    if (target == cand[task]) target = (target + 1 + rng.nextInt(m - 1)) % m;
                    cand[task] = target;
                    double f = eval(cand, tasks, vms, ref, holder);
                    if (f < gbestFit) {                 // first-improvement acceptance
                        accepted++;
                        gbestFit = f; gbestMap = cand; gbestEval = holder[0];
                        gbestDispatch = holder[0].dispatchTimes().clone();
                        gbest[task] = target + 0.5;     // write the move back into the swarm
                    }
                }
                log("hc", it + 1, gbestFit, accepted);
            }
            conv.add(gbestFit);
        }

        return new ScheduleResult(gbestMap, gbestDispatch, gbestFit,
                System.currentTimeMillis() - t0, fe, conv);
    }

    /** VM whose last task finishes latest (the one that defines the makespan). */
    static int bottleneckVm(ScheduleEvaluator.EvaluationResult r, int[] map, int m) {
        double[] last = new double[m];
        double[] fin = r.finishTimes();
        for (int j = 0; j < map.length; j++) if (fin[j] > last[map[j]]) last[map[j]] = fin[j];
        int b = 0;
        for (int k = 1; k < m; k++) if (last[k] > last[b]) b = k;
        return b;
    }

    /** VM with the smallest assigned work relative to its capacity. */
    static int leastLoadedVm(ScheduleEvaluator.EvaluationResult r, int[] map, List<Vm> vms, int exclude) {
        int best = -1;
        double bestLoad = Double.MAX_VALUE;
        double[] work = r.workPerVm();
        for (int k = 0; k < vms.size(); k++) {
            if (k == exclude) continue;
            double load = work[k] / (vms.get(k).getMips() * vms.get(k).getPesNumber());
            if (load < bestLoad) { bestLoad = load; best = k; }
        }
        return best < 0 ? 0 : best;
    }

    private static int randomTaskOn(int[] map, int vm, Random rng) {
        int count = 0;
        for (int a : map) if (a == vm) count++;
        if (count == 0) return -1;
        int pick = rng.nextInt(count);
        for (int j = 0; j < map.length; j++) if (map[j] == vm && pick-- == 0) return j;
        return -1;
    }

    private void log(String phase, int iter, double fit, int extra) {
        if (trace != null) trace.add(phase + "," + iter + "," + fit + "," + extra + "," + fe);
    }
}
