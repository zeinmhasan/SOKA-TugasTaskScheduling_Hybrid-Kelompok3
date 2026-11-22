import java.util.List;

import org.cloudsimplus.vms.Vm;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

public class BaselinesTest {

    @Test
    void olbReferenceProducesValidSchedule() throws Exception {
        List<TaskSpec> tasks = DatasetLoader.load(DatasetLoader.resolvePath("wave1/workload_100.csv"));
        List<Vm> vms = DatacenterFactory.buildVms();
        var olb = Baselines.runOlb(tasks, vms, new ScheduleEvaluator());
        assertEquals(tasks.size(), olb.mapping().length);
        for (int vm : olb.mapping()) assertTrue(vm >= 0 && vm < vms.size());
        assertTrue(olb.fitness() > 0, "OLB makespan must be positive");
    }
}
