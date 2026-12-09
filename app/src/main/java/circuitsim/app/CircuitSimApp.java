package circuitsim.app;

import circuitsim.core.model.Circuit;
import circuitsim.core.netlist.CircuitCompiler;
import circuitsim.core.netlist.Problem;
import circuitsim.core.netlist.Snapshot;
import circuitsim.core.parts.Values;
import javafx.animation.AnimationTimer;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ComboBoxBase;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToolBar;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The main window: toolbar on top, parts left, schematic centre, properties right, problems below. */
public final class CircuitSimApp extends Application {
    private final Document doc = new Document();
    private SimulationController sim;
    private Stage stage;
    private SchematicCanvas canvas;
    private PropertiesPane properties;
    private PalettePane palette;
    private final ListView<Problem> problems = new ListView<>();
    private TabPane bottomTabs;
    private Tab problemsTab;
    private final Label status = new Label();
    private final Label stateLabel = new Label("Stopped");
    private final Label timeLabel = new Label("t = 0 s");
    private final Button runButton = new Button("▶ Run");
    private ToggleButton wireButton;
    private Snapshot shownSnapshot;
    private boolean spaceDown;
    private AnimationTimer uiTimer;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        sim = new SimulationController(this::simulationStateChanged);
        canvas = new SchematicCanvas(doc, sim);
        properties = new PropertiesPane(doc, sim);
        palette = new PalettePane(canvas::beginPlace);

        problems.setCellFactory(v -> new ProblemCell());
        Runnable selectProblem = () -> {
            Problem p = problems.getSelectionModel().getSelectedItem();
            if (p != null && !p.componentIds().isEmpty()) {
                Set<String> ids = new LinkedHashSet<>();
                for (String id : p.componentIds()) if (doc.circuit().find(id).isPresent()) ids.add(id);
                doc.select(ids, Set.of());
            }
        };
        problems.getSelectionModel().selectedItemProperty().addListener((o, a, p) -> selectProblem.run());
        problems.setOnMouseClicked(e -> {
            selectProblem.run();
            canvas.requestFocus();
        });
        problems.setPlaceholder(new Label("No problems found."));

        bottomTabs = new TabPane(problemsTab = new Tab("Problems", problems));
        bottomTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        ScrollPane propsScroll = new ScrollPane(properties);
        propsScroll.setFitToWidth(true);
        SplitPane centre = new SplitPane(canvas, bottomTabs);
        centre.setOrientation(Orientation.VERTICAL);
        centre.setDividerPositions(0.68);
        SplitPane main = new SplitPane(palette, centre, propsScroll);
        main.setDividerPositions(0.16, 0.8);
        SplitPane.setResizableWithParent(palette, false);
        SplitPane.setResizableWithParent(propsScroll, false);

        status.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(status, Priority.ALWAYS);
        HBox statusBar = new HBox(status);
        statusBar.getStyleClass().add("status-bar");

        BorderPane root = new BorderPane(main);
        root.setTop(toolBar());
        root.setBottom(statusBar);

        Scene scene = new Scene(root, 1280, 800);
        scene.getStylesheets().add(getClass().getResource("app.css").toExternalForm());
        // Space: hold and drag to pan the schematic; a tap without panning runs or pauses.
        scene.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            Node focus = scene.getFocusOwner();
            if (e.getCode() == KeyCode.SPACE
                    && !e.isShortcutDown() && !e.isControlDown() && !e.isAltDown() && !e.isMetaDown()
                    && !(focus instanceof TextInputControl)
                    && !(focus instanceof ButtonBase)
                    && !(focus instanceof ComboBoxBase<?>)
                    && !(focus instanceof ListView<?>)
                    && !(focus instanceof TreeView<?>)) {
                if (!spaceDown) {
                    spaceDown = true;
                    canvas.setSpaceHeld(true);
                }
                e.consume();
            }
        });
        scene.addEventFilter(KeyEvent.KEY_RELEASED, e -> {
            if (e.getCode() == KeyCode.SPACE && spaceDown) {
                spaceDown = false;
                if (!canvas.setSpaceHeld(false)) toggleRun();
                e.consume();
            }
        });
        stage.focusedProperty().addListener((o, was, focused) -> {
            if (!focused && spaceDown) {
                // The key-up may never arrive once the window loses focus.
                spaceDown = false;
                canvas.setSpaceHeld(false);
            }
        });
        canvas.setStatusSink(status::setText);
        canvas.setToolListener(() -> wireButton.setSelected(canvas.tool() == SchematicCanvas.Tool.WIRE));
        doc.addListener(this::documentChanged);

        stage.setTitle("CircuitSim");
        stage.setScene(scene);
        stage.setOnCloseRequest(e -> shutdown());
        stage.show();
        startTimers();
        Platform.runLater(() -> {
            canvas.fit();
            canvas.requestFocus();
        });
    }

    // ------------------------------------------------------------ toolbar

    private ToolBar toolBar() {
        runButton.setOnAction(e -> toggleRun());
        runButton.setTooltip(new Tooltip("Run or pause the simulation (Space)"));
        runButton.setMinWidth(80);
        Button reset = new Button("⟲ Reset");
        reset.setTooltip(new Tooltip("Stop and return to the initial state"));
        reset.setOnAction(e -> resetSimulation());
        Button newBtn = new Button("New");
        newBtn.setOnAction(e -> newCircuit());
        wireButton = new ToggleButton("Wire");
        wireButton.setTooltip(new Tooltip("Draw wires (W). Tip: you can also drag from any pin."));
        wireButton.setOnAction(e -> {
            if (wireButton.isSelected()) canvas.beginWireTool();
            else canvas.selectTool();
        });
        Button rotate = new Button("Rotate");
        rotate.setTooltip(new Tooltip("Rotate the selection (R)"));
        rotate.setOnAction(e -> canvas.rotateSelection());
        Button delete = new Button("Delete");
        delete.setOnAction(e -> canvas.deleteSelection());
        Button check = new Button("Check");
        check.setOnAction(e -> showProblems(CircuitCompiler.check(doc.circuit())));
        ToggleButton voltages = new ToggleButton("Voltages");
        voltages.setSelected(true);
        voltages.setOnAction(e -> canvas.setShowVoltages(voltages.isSelected()));
        Button zoomOut = new Button("−");
        zoomOut.setTooltip(new Tooltip("Zoom out"));
        zoomOut.setOnAction(e -> canvas.zoomBy(1 / 1.25));
        Button zoomIn = new Button("+");
        zoomIn.setTooltip(new Tooltip("Zoom in"));
        zoomIn.setOnAction(e -> canvas.zoomBy(1.25));
        Button fit = new Button("Fit");
        fit.setOnAction(e -> canvas.fit());
        stateLabel.getStyleClass().add("state-label");
        timeLabel.getStyleClass().add("time-label");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        return new ToolBar(runButton, reset, new Separator(), newBtn, wireButton, rotate, delete, check, voltages,
                new Separator(), zoomOut, zoomIn, fit, spacer, stateLabel, timeLabel);
    }

    // ------------------------------------------------------------ simulation

    private void toggleRun() {
        if (sim.state() == SimulationController.State.RUNNING) {
            sim.pause();
        } else {
            if (!sim.isActive()) shownSnapshot = null;
            sim.run(doc.circuit(), doc.revision());
        }
    }

    private void resetSimulation() {
        sim.reset("Stopped — values back to their initial state");
        shownSnapshot = null;
        showProblems(CircuitCompiler.check(doc.circuit()));
    }

    private void simulationStateChanged(SimulationController.State state, String message, List<Problem> list) {
        Runnable update = () -> {
            stateLabel.setText(switch (state) {
                case RUNNING -> "● Running";
                case PAUSED -> "❚❚ Paused";
                case FAILED -> "✖ Stopped by an error";
                case STOPPED -> "■ Stopped";
            });
            runButton.setText(state == SimulationController.State.RUNNING ? "❚❚ Pause" : "▶ Run");
            status.setText(message);
            boolean errors = list.stream().anyMatch(Problem::isError);
            if (state == SimulationController.State.FAILED || errors) {
                showProblems(list);
                bottomTabs.getSelectionModel().select(problemsTab);
            } else if (state == SimulationController.State.RUNNING || state == SimulationController.State.PAUSED) {
                showProblems(list);
            }
            if (state == SimulationController.State.STOPPED || state == SimulationController.State.FAILED) {
                timeLabel.setText(state == SimulationController.State.FAILED ? timeLabel.getText() : "t = 0 s");
                canvas.redraw();
                properties.refreshReadings();
            }
        };
        if (Platform.isFxApplicationThread()) update.run();
        else Platform.runLater(update);
    }

    private void startTimers() {
        uiTimer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                Snapshot s = sim.latest();
                if (s != shownSnapshot) {
                    shownSnapshot = s;
                    canvas.redraw();
                    properties.refreshReadings();
                    if (s != null) timeLabel.setText("t = " + Values.format(s.time(), "s"));
                }
            }
        };
        uiTimer.start();
    }

    // ------------------------------------------------------------ document events

    private void documentChanged(Document.Change change, String componentId) {
        switch (change) {
            case STRUCTURE -> {
                if (sim.state() != SimulationController.State.STOPPED) {
                    sim.reset("Circuit changed — simulation reset. Press Run to start again.");
                    shownSnapshot = null;
                }
                showProblems(CircuitCompiler.check(doc.circuit()));
                properties.rebuild();
            }
            case PROPERTY -> {
                if (sim.state() != SimulationController.State.STOPPED) {
                    sim.reset("Circuit changed — simulation reset. Press Run to start again.");
                    shownSnapshot = null;
                }
                properties.refreshValues();
                showProblems(CircuitCompiler.check(doc.circuit()));
            }
            case SELECTION -> properties.rebuild();
        }
        canvas.redraw();
    }

    private void showProblems(List<Problem> list) {
        problems.getSelectionModel().clearSelection();
        problems.getItems().setAll(list);
        long errors = list.stream().filter(Problem::isError).count();
        problemsTab.setText(list.isEmpty() ? "Problems" : "Problems (" + list.size() + ")");
        Set<String> ids = new LinkedHashSet<>();
        for (Problem p : list) ids.addAll(p.componentIds());
        canvas.setHighlighted(ids);
        if (errors > 0) problemsTab.setStyle("-fx-font-weight: bold;");
        else problemsTab.setStyle("");
    }

    private static final class ProblemCell extends ListCell<Problem> {
        @Override
        protected void updateItem(Problem p, boolean empty) {
            super.updateItem(p, empty);
            if (empty || p == null) {
                setGraphic(null);
                setText(null);
                return;
            }
            Label kind = new Label(p.isError() ? "✖ Error" : "⚠ Warning");
            kind.getStyleClass().add(p.isError() ? "problem-error" : "problem-warning");
            kind.setMinWidth(80);
            Label message = new Label(p.message());
            message.setWrapText(true);
            Label hint = new Label(p.hint());
            hint.getStyleClass().add("muted");
            hint.setWrapText(true);
            VBox text = new VBox(message, hint);
            HBox row = new HBox(8, kind, text);
            row.setPadding(new Insets(2));
            setGraphic(row);
            setText(null);
        }
    }

    private void newCircuit() {
        sim.reset(null);
        shownSnapshot = null;
        canvas.selectTool();
        doc.load(new Circuit());
        canvas.fit();
    }

    @Override
    public void stop() {
        shutdown();
    }

    private void shutdown() {
        if (uiTimer != null) {
            uiTimer.stop();
            uiTimer = null;
        }
        if (sim != null) sim.shutdown();
    }
}
