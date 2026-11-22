import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.cloudsimplus.brokers.DatacenterBrokerSimple;
import org.cloudsimplus.cloudlets.CloudletSimple;
import org.cloudsimplus.core.CloudSimPlus;
import org.cloudsimplus.datacenters.Datacenter;
import org.cloudsimplus.vms.Vm;

/**
 * Runs H-PSO and PSO-HC on every workload of the wave manifest (multi-seed),
 * replays each best schedule once in CloudSim Plus and appends the official metrics.
 */
public class ExperimentRunner {

    public record ExperimentConfig(
            int popSize, int feMax, int seedsSmall, int seedsLarge, int thresholdSmall,
            double wMax, double wMin, double c1, double c2, double vMax,
            double seedFraction, double seedPerturb, int hcSteps,
            double priceDc0, double priceDc1
    ) {
        public static ExperimentConfig load(Path file) {
            Properties p = new Properties();
            Path resolved = Files.exists(file) ? file : DatasetLoader.resolvePath(file.toString());
            if (Files.exists(resolved)) {
                try (var in = new FileInputStream(resolved.toFile())) {
                    p.load(in);
                } catch (IOException e) {
                    System.err.println("Failed to read " + file + ", using defaults: " + e.getMessage());
                }
            }
            return new ExperimentConfig(
                    Integer.parseInt(p.getProperty("pop.size", "30")),
                    Integer.parseInt(p.getProperty("fe.max", "3000")),
                    Integer.parseInt(p.getProperty("seeds.small", "5")),
                    Integer.parseInt(p.getProperty("seeds.large", "3")),
                    Integer.parseInt(p.getProperty("threshold.small.tasks", "1000")),
                    Double.parseDouble(p.getProperty("pso.w.max", "0.9")),
                    Double.parseDouble(p.getProperty("pso.w.min", "0.4")),
                    Double.parseDouble(p.getProperty("pso.c1", "1.496")),
                    Double.parseDouble(p.getProperty("pso.c2", "1.496")),
                    Double.parseDouble(p.getProperty("pso.vmax", "2.0")),
                    Double.parseDouble(p.getProperty("hpso.seed.fraction", "0.5")),
                    Double.parseDouble(p.getProperty("hpso.seed.perturb", "0.10")),
                    Integer.parseInt(p.getProperty("psohc.steps", "10")),
                    Double.parseDouble(p.getProperty("price.dc0", "1.0")),
                    Double.parseDouble(p.getProperty("price.dc1", "1.5"))
            );
        }
    }

    public record WorkloadEntry(int wave, int runOrder, int tasks, String file) {}

    public static List<WorkloadEntry> loadManifest(Path manifestPath) throws IOException {
        Path resolved = DatasetLoader.resolvePath(manifestPath.toString());
        List<WorkloadEntry> entries = new ArrayList<>();
        List<String> lines = Files.readAllLines(resolved);
        for (int i = 1; i < lines.size(); i++) {
            String l = lines.get(i).trim();
            if (l.isEmpty()) continue;
            String[] f = l.split(",");
            entries.add(new WorkloadEntry(Integer.parseInt(f[0].trim()), Integer.parseInt(f[1].trim()),
                    Integer.parseInt(f[2].trim()), f[3].trim()));
        }
        return entries;
    }

    /** Builds the hybrid scheduler for "HPSO" or "PSOHC". */
    public static HybridPso build(String algo, ExperimentConfig cfg) {
        return switch (algo.toUpperCase()) {
            case "HPSO" -> new HybridPso(cfg.popSize(), cfg.feMax(), cfg.wMax(), cfg.wMin(), cfg.c1(), cfg.c2(),
                    cfg.vMax(), new CommonFitness(), ScheduleEvaluator.QueuePolicy.FCFS,
                    HybridPso.Seeding.HEURISTIC, cfg.seedFraction(), cfg.seedPerturb(), 0);
            case "PSOHC" -> new HybridPso(cfg.popSize(), cfg.feMax(), cfg.wMax(), cfg.wMin(), cfg.c1(), cfg.c2(),
                    cfg.vMax(), new CommonFitness(), ScheduleEvaluator.QueuePolicy.FCFS,
                    HybridPso.Seeding.RANDOM, 0, 0, cfg.hcSteps());
            default -> throw new IllegalArgumentException("Unknown algorithm: " + algo + " (use HPSO or PSOHC)");
        };
    }

    public static MetricsCalculator.ExtendedMetrics replayInCloudSim(
            String schedulerName, String workloadLabel, int wave, long seed, long schedTimeMs, int feUsed,
            double finalFitness, int[] mapping, double[] dispatchTimes, List<TaskSpec> tasks,
            double dc0Price, double dc1Price) {
        CloudSimPlus sim = new CloudSimPlus();
        var infra = DatacenterFactory.buildDatacenters(sim);
        var broker = new DatacenterBrokerSimple(sim);
        List<Vm> vms = DatacenterFactory.buildVms();
        List<Datacenter> dcs = infra.datacenters();
        broker.setDatacenterMapper((lastDc, vm) -> dcs.get((int) (vm.getId() % dcs.size())));
        broker.submitVmList(vms);

        List<CloudletSimple> cloudlets = new ArrayList<>();
        Map<Long, Vm> target = new HashMap<>();
        for (int i = 0; i < tasks.size(); i++) {
            Vm vm = vms.get(mapping[i]);
            CloudletSimple cl = DatasetLoader.toCloudlet(tasks.get(i));
            cl.setSubmissionDelay(dispatchTimes[i]);
            cl.setVm(vm);
            cloudlets.add(cl);
            target.put(cl.getId(), vm);
        }
        broker.setVmMapper(cl -> target.getOrDefault(cl.getId(), Vm.NULL));
        broker.submitCloudletList(cloudlets);
        sim.start();

        Map<Long, TaskSpec> specs = new HashMap<>();
        for (TaskSpec t : tasks) specs.put(t.id(), t);
        var finished = broker.getCloudletFinishedList();
        if (finished.size() != tasks.size()) {
            System.err.printf("WARNING: only %d of %d cloudlets finished in replay!%n", finished.size(), tasks.size());
        }
        return MetricsCalculator.compute(schedulerName, workloadLabel, wave, seed, schedTimeMs, feUsed, finalFitness,
                finished, specs, infra, vms, dc0Price, dc1Price);
    }

    public static void runWorkload(WorkloadEntry entry, ExperimentConfig cfg, List<String> algos,
                                   Path resultsCsv, Path convergenceDir) throws Exception {
        List<TaskSpec> tasks = DatasetLoader.load(DatasetLoader.resolvePath(entry.file()));
        List<Vm> vms = DatacenterFactory.buildVms();
        ScheduleEvaluator evaluator = new ScheduleEvaluator(cfg.priceDc0(), cfg.priceDc1());
        System.out.printf("%n=== WORKLOAD %s (wave %d, N=%d) ===%n", entry.file(), entry.wave(), entry.tasks());

        // OLB only provides the normalisation constants M0/E0 of the shared fitness (not reported).
        var olb = Baselines.runOlb(tasks, vms, evaluator);
        var olbEval = evaluator.evaluate(olb.mapping(), tasks, vms, ScheduleEvaluator.QueuePolicy.FCFS);
        var ref = new ScheduleEvaluator.BaselineReference(olbEval.makespan(), olbEval.energyWh(), 0, 0);

        int seedCount = entry.tasks() <= cfg.thresholdSmall() ? cfg.seedsSmall() : cfg.seedsLarge();
        for (String algo : algos) {
            HybridPso scheduler = build(algo, cfg);
            String name = algo.toUpperCase();
            for (int k = 0; k < seedCount; k++) {
                long seed = 1000L * entry.wave() + entry.tasks() + 17L * k;
                System.out.printf("  %-6s seed=%d ... ", name, seed);
                var res = scheduler.schedule(tasks, vms, null, ref, seed);
                var metrics = replayInCloudSim(name, entry.file(), entry.wave(), seed, res.schedTimeMs(),
                        res.feUsed(), res.fitness(), res.mapping(), res.dispatchTimes(), tasks,
                        cfg.priceDc0(), cfg.priceDc1());
                MetricsCalculator.appendToCsv(resultsCsv, metrics);
                System.out.printf("makespan=%.1f s%n", metrics.makespan());

                if (convergenceDir != null) {
                    Files.createDirectories(convergenceDir);
                    Path f = convergenceDir.resolve(String.format("%s_wave%d_N%d_seed%d.csv",
                            name.toLowerCase(), entry.wave(), entry.tasks(), seed));
                    StringBuilder sb = new StringBuilder("iteration,fe,best_fitness\n");
                    int perIter = cfg.popSize() + ("PSOHC".equals(name) ? cfg.hcSteps() : 0);
                    for (int it = 0; it < res.convergenceHistory().size(); it++) {
                        sb.append(it).append(',').append(cfg.popSize() + it * perIter).append(',')
                                .append(res.convergenceHistory().get(it)).append('\n');
                    }
                    Files.writeString(f, sb.toString(), StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
                }
            }
        }
    }
}
