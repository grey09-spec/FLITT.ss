/**
 * Starts the app from the classpath. JavaFX refuses to start a main class that
 * extends Application unless JavaFX is on the module path, so VS Code's Run
 * button and plain jars go through this class instead.
 */
public class Launcher {
    public static void main(String[] args) {
        App.main(args);
    }
}
