import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * CLI entry point: H-PSO vs PSO-HC on the wave 1-3 workloads.
 *
 * <pre>
 *   mvn compile exec:java                                              (both hybrids, waves 1,2,3)
 *   mvn compile exec:java "-Dexec.args=--waves 1"
 *   mvn compile exec:java "-Dexec.args=--workload wave1/workload_500.csv"
 *   mvn compile exec:java "-Dexec.args=--algos hpso --fresh"
 * </pre>
 */
public class Main {

    public static void main(String[] args) throws Exception {
        var cfg = ExperimentRunner.ExperimentConfig.load(Path.of("config/params.properties"));

        List<String> algos = new ArrayList<>(List.of("HPSO", "PSOHC"));
        List<Integer> waves = new ArrayList<>(List.of(1, 2, 3));
        String singleWorkload = null;
        boolean fresh = false;

        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (a.equalsIgnoreCase("--algos") && i + 1 < args.length) {
                algos = Arrays.stream(args[++i].split(",")).map(String::trim).map(String::toUpperCase).toList();
            } else if (a.equalsIgnoreCase("--waves") && i + 1 < args.length) {
                waves = Arrays.stream(args[++i].split(",")).map(String::trim).map(Integer::parseInt).toList();
            } else if (a.equalsIgnoreCase("--workload") && i + 1 < args.length) {
                singleWorkload = args[++i];
            } else if (a.equalsIgnoreCase("--fresh")) {
                fresh = true;
            }
        }

        Path resultsCsv = Path.of("results/results_hybrid.csv");
        Path convergenceDir = Path.of("results/convergence");
        Files.createDirectories(resultsCsv.getParent());
        if (fresh) Files.deleteIfExists(resultsCsv);

        if (singleWorkload != null) {
            int n = DatasetLoader.load(DatasetLoader.resolvePath(singleWorkload)).size();
            ExperimentRunner.runWorkload(new ExperimentRunner.WorkloadEntry(1, 1, n, singleWorkload),
                    cfg, algos, resultsCsv, convergenceDir);
        } else {
            System.out.printf(">>> H-PSO vs PSO-HC | waves %s | algos %s <<<%n", waves, algos);
            for (var entry : ExperimentRunner.loadManifest(Path.of("data/wave_manifest.csv"))) {
                if (waves.contains(entry.wave())) {
                    ExperimentRunner.runWorkload(entry, cfg, algos, resultsCsv, convergenceDir);
                }
            }
        }
        System.out.println("\nDone. Results: " + resultsCsv + " | convergence: " + convergenceDir);
    }
}
