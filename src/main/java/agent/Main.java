package agent;

import agent.controller.AgentController;
import agent.gemini.GeminiClient;
import agent.tools.PendingAssignmentsTool;
import agent.ui.MainWindow;
import agent.util.EnvLoader;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.nio.file.Path;

/**
 * Application entry point for the AI-Java-Agent-KULAC desktop application.
 * Loads environment configuration, wires the domain tools, Gemini client, and
 * controller, and launches the Swing UI on the Event Dispatch Thread (EDT).
 */
public class Main {

    public static void main(String[] args) {
        EnvLoader env = EnvLoader.load(Path.of(".env"));
        String apiKey = env.get("GEMINI_API_KEY", "");
        String model = env.get("GEMINI_MODEL", "gemini-2.5-flash");

        PendingAssignmentsTool assignmentsTool = new PendingAssignmentsTool(Path.of("data", "assignments.json"));
        GeminiClient geminiClient = new GeminiClient(apiKey, model);
        AgentController controller = new AgentController(assignmentsTool, geminiClient);

        SwingUtilities.invokeLater(() -> {
            applyBestLookAndFeel();
            MainWindow window = new MainWindow(controller);
            window.setVisible(true);
        });
    }

    private static void applyBestLookAndFeel() {
        try {
            for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
                if ("Nimbus".equals(info.getName())) {
                    UIManager.setLookAndFeel(info.getClassName());
                    return;
                }
            }
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // Fall back to default cross-platform LookAndFeel if Nimbus/System is unavailable.
        }
    }
}
