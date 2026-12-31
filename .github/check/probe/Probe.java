import net.fabricmc.api.ClientModInitializer;

public class Probe implements ClientModInitializer {
    public void onInitializeClient() {
        for (String name : System.getProperty("probe.classes").split(",")) {
            try {
                Class.forName(name, false, Probe.class.getClassLoader());
                System.out.println("PROBE ok " + name);
            } catch (Throwable t) {
                System.out.println("PROBE fail " + name + " " + t);
                for (Throwable c = t.getCause(); c != null; c = c.getCause()) System.out.println("PROBE cause " + c);
            }
        }
    }
}
