package circuitsim.app;

import javafx.application.Application;

/** Plain entry point, so the app also starts from a class path (jpackage, IDE) without JavaFX module flags. */
public final class Launcher {
    private Launcher() {}

    public static void main(String[] args) {
        Application.launch(CircuitSimApp.class, args);
    }
}
