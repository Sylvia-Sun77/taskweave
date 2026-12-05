package taskweave.ui;

import javafx.application.Application;

// run this class, not MainApp. starting from a class that does not extend Application
// lets JavaFX run from the normal classpath without extra VM arguments
// (why: when the main class itself extends Application, Java checks for the JavaFX modules first
// and stops with "JavaFX runtime components are missing" if JavaFX is only on the classpath.
// Launcher is a plain class, so that check is skipped, and it then starts MainApp for us)
public class Launcher {

    // program entry point: only hands the work over to JavaFX
    public static void main(String[] args) {
        // launch(): start JavaFX, create a MainApp object and call its start(stage) method
        Application.launch(MainApp.class, args);
    }
}
