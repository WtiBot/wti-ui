import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import java.io.PrintWriter;
final class SpockRun {
    public static void main(String[] args) {
        SummaryGeneratingListener receipt = new SummaryGeneratingListener();
        LauncherFactory.create().execute(LauncherDiscoveryRequestBuilder.request()
            .selectors(DiscoverySelectors.selectClass("net.wti.ui.quest.impl.ChecklistTreeViewSpec")).build(),receipt);
        PrintWriter out = new PrintWriter(System.out, true);
        receipt.getSummary().printTo(out);
        receipt.getSummary().printFailuresTo(out);
        if (receipt.getSummary().getTestsSucceededCount() < 1 || receipt.getSummary().getTotalFailureCount() != 0)
            System.exit(1);
    }
}
