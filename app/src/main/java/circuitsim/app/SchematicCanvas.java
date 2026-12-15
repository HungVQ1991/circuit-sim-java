package circuitsim.app;

import circuitsim.core.edit.Edits;
import circuitsim.core.model.Circuit;
import circuitsim.core.model.Component;
import circuitsim.core.model.Point;
import circuitsim.core.model.Wire;
import circuitsim.core.netlist.CompiledCircuit;
import circuitsim.core.netlist.Connectivity;
import circuitsim.core.netlist.Snapshot;
import circuitsim.core.parts.PartDef;
import circuitsim.core.parts.Parts;
import circuitsim.core.parts.Values;
import circuitsim.engine.digital.Logic;
import javafx.geometry.VPos;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;
import javafx.scene.transform.Affine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** The schematic editor: grid, parts, wires, live values; place, wire, select, move, zoom and pan. */
final class SchematicCanvas extends Pane {
    static final double GRID = 16;

    enum Tool { SELECT, WIRE, PLACE }

    private static final Color BACKGROUND = Color.WHITE;
    private static final Color GRID_DOT = Color.web("#c8ccd4");
    private static final Color INK = Color.web("#1d2330");
    private static final Color SELECTED = Color.web("#1f6feb");
    private static final Color PROBLEM = Color.web("#d64545");
    private static final Color WIRE = Color.web("#3a4250");

    private final Canvas canvas = new Canvas();
    private final Document doc;
    private final SimulationController sim;
    private double zoom = 1.25;
    private double panX = 60;
    private double panY = 60;

    private Tool tool = Tool.SELECT;
    private boolean stickyWireTool;
    private String placeType;
    private int placeRotation;
    private Point mouseGrid = new Point(0, 0);
    private boolean mouseInside;

    private List<Point> wirePoints;
    private boolean wireByDrag;

    private Circuit dragBase;
    private Point dragStart;
    private int lastDragDx;
    private int lastDragDy;
    private boolean dragging;
    private Set<String> dragParts = Set.of();
    private Set<Wire> dragWires = Set.of();
    private Component pendingToggle;

    private double[] band;
    private double panMouseX;
    private double panMouseY;
    private boolean panning;
    private MouseButton panButton;
    private boolean spaceHeld;
    private boolean spacePanned;

    private Set<String> highlighted = Set.of();
    private boolean showVoltages = true;
    private Consumer<String> status = s -> { };
    private Runnable toolListener = () -> { };

    private long connectivityRevision = -1;
    private Connectivity connectivity;

    SchematicCanvas(Document doc, SimulationController sim) {
        this.doc = doc;
        this.sim = sim;
        getChildren().add(canvas);
        setFocusTraversable(true);
        setMinSize(200, 150);
        setOnMousePressed(this::pressed);
        setOnMouseDragged(this::dragged);
        setOnMouseReleased(this::released);
        setOnMouseMoved(this::moved);
        setOnMouseEntered(e -> mouseInside = true);
        setOnMouseExited(e -> {
            mouseInside = false;
            redraw();
        });
        setOnScroll(this::scrolled);
        setOnKeyPressed(this::keyPressed);
    }

    // ------------------------------------------------------------ public controls

    void setStatusSink(Consumer<String> sink) { this.status = sink; }

    void setToolListener(Runnable r) { this.toolListener = r; }

    Tool tool() { return tool; }

    void setHighlighted(Set<String> ids) {
        highlighted = Set.copyOf(ids);
        redraw();
    }

    void setShowVoltages(boolean show) {
        showVoltages = show;
        redraw();
    }

    double zoom() { return zoom; }

    /** Starts placing a part: it follows the mouse until clicked. */
    void beginPlace(String type) {
        cancelOperation();
        tool = Tool.PLACE;
        placeType = type;
        placeRotation = 0;
        setCursor(Cursor.CROSSHAIR);
        toolListener.run();
        requestFocus();
        redraw();
    }

    void beginWireTool() {
        cancelOperation();
        tool = Tool.WIRE;
        stickyWireTool = true;
        setCursor(Cursor.CROSSHAIR);
        toolListener.run();
        requestFocus();
        redraw();
    }

    void selectTool() {
        cancelOperation();
        redraw();
    }

    void zoomBy(double factor) {
        zoomAround(getWidth() / 2, getHeight() / 2, factor);
    }

    /** Fits the whole circuit in view. */
    void fit() {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        double[] b = circuitBounds(doc.circuit());
        if (b == null) {
            zoom = 1.25;
            panX = 60;
            panY = 60;
        } else {
            double w = Math.max(1, b[2] - b[0] + 4), h = Math.max(1, b[3] - b[1] + 4);
            zoom = clampZoom(Math.min(getWidth() / (w * GRID), getHeight() / (h * GRID)));
            double s = zoom * GRID;
            panX = getWidth() / 2 - (b[0] + b[2]) / 2 * s;
            panY = getHeight() / 2 - (b[1] + b[3]) / 2 * s;
        }
        redraw();
    }

    // ------------------------------------------------------------ geometry helpers

    private double scale() { return zoom * GRID; }

    private double worldX(double sx) { return (sx - panX) / scale(); }

    private double worldY(double sy) { return (sy - panY) / scale(); }

    private Point snap(double sx, double sy) {
        return new Point((int) Math.round(worldX(sx)), (int) Math.round(worldY(sy)));
    }

    private static double clampZoom(double z) { return Math.max(0.25, Math.min(4, z)); }

    private void zoomAround(double sx, double sy, double factor) {
        double wx = worldX(sx), wy = worldY(sy);
        zoom = clampZoom(zoom * factor);
        panX = sx - wx * scale();
        panY = sy - wy * scale();
        redraw();
        status.accept("Zoom " + Math.round(zoom * 100) + "%");
    }

    private Connectivity connectivity() {
        if (connectivityRevision != doc.revision() || connectivity == null) {
            connectivity = Connectivity.of(doc.circuit());
            connectivityRevision = doc.revision();
        }
        return connectivity;
    }

    private Component hitComponent(double wx, double wy) {
        List<Component> comps = doc.circuit().components();
        for (int i = comps.size() - 1; i >= 0; i--) {
            Component c = comps.get(i);
            int[] b = Parts.get(c.type()).worldBounds(c);
            if (wx >= b[0] - 0.3 && wx <= b[2] + 0.3 && wy >= b[1] - 0.3 && wy <= b[3] + 0.3) return c;
        }
        return null;
    }

    private Wire hitWire(double wx, double wy) {
        double tol = Math.max(0.3, 5 / scale());
        for (Wire w : doc.circuit().wires()) {
            List<Point> pts = w.points();
            for (int i = 0; i + 1 < pts.size(); i++) {
                if (distanceToSegment(wx, wy, pts.get(i), pts.get(i + 1)) <= tol) return w;
            }
        }
        return null;
    }

    private static double distanceToSegment(double x, double y, Point a, Point b) {
        double dx = b.x() - a.x(), dy = b.y() - a.y();
        double len2 = dx * dx + dy * dy;
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - a.x()) * dx + (y - a.y()) * dy) / len2));
        return Math.hypot(x - (a.x() + t * dx), y - (a.y() + t * dy));
    }

    /** A pin within reach of the mouse, or null. */
    private Point pinNear(double wx, double wy) {
        double tol = Math.max(0.35, 6 / scale());
        for (Component c : doc.circuit().components()) {
            PartDef def = Parts.get(c.type());
            for (int i = 0; i < def.pins().size(); i++) {
                Point p = def.pinPosition(c, i);
                if (Math.abs(p.x() - wx) <= tol && Math.abs(p.y() - wy) <= tol) return p;
            }
        }
        return null;
    }

    private boolean isConnectionPoint(Point p) {
        for (Component c : doc.circuit().components()) {
            PartDef def = Parts.get(c.type());
            for (int i = 0; i < def.pins().size(); i++) if (def.pinPosition(c, i).equals(p)) return true;
        }
        for (Wire w : doc.circuit().wires()) if (w.contains(p)) return true;
        return false;
    }

    private static double[] circuitBounds(Circuit c) {
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        for (Component comp : c.components()) {
            int[] b = Parts.get(comp.type()).worldBounds(comp);
            x0 = Math.min(x0, b[0]);
            y0 = Math.min(y0, b[1]);
            x1 = Math.max(x1, b[2]);
            y1 = Math.max(y1, b[3]);
        }
        for (Wire w : c.wires()) {
            for (Point p : w.points()) {
                x0 = Math.min(x0, p.x());
                y0 = Math.min(y0, p.y());
                x1 = Math.max(x1, p.x());
                y1 = Math.max(y1, p.y());
            }
        }
        return x0 == Double.MAX_VALUE ? null : new double[] {x0, y0, x1, y1};
    }

    // ------------------------------------------------------------ editing actions

    private void placePart(String type, Point at, int rotation) {
        String[] id = new String[1];
        doc.edit(c -> id[0] = Edits.place(c, type, at.x(), at.y(), rotation).id());
        doc.select(Set.of(id[0]), Set.of());
    }

    void deleteSelection() {
        if (!doc.hasSelection()) return;
        Set<String> parts = doc.selectedParts();
        Set<Wire> wires = doc.selectedWires();
        doc.edit(c -> Edits.delete(c, parts, wires));
        doc.clearSelection();
    }

    void rotateSelection() {
        if (tool == Tool.PLACE) {
            placeRotation = (placeRotation + 1) % 4;
            redraw();
            return;
        }
        Set<String> parts = doc.selectedParts();
        if (parts.isEmpty()) return;
        Set<Wire> wires = doc.selectedWires();
        doc.edit(c -> Edits.rotate(c, parts));
        Set<Wire> remaining = new LinkedHashSet<>(doc.circuit().wires());
        remaining.retainAll(wires);
        doc.select(parts, remaining);
    }

    private void moveSelection(int dx, int dy) {
        Set<String> parts = doc.selectedParts();
        Set<Wire> wires = doc.selectedWires();
        if (parts.isEmpty() && wires.isEmpty()) return;
        doc.edit(c -> Edits.move(c, parts, wires, dx, dy));
        Set<Wire> moved = new LinkedHashSet<>();
        for (Wire w : wires) moved.add(w.translate(dx, dy));
        doc.select(parts, moved);
    }

    private void toggle(Component c) {
        if (sim.isActive()) {
            sim.toggle(c.id());
            return;
        }
        String key = c.type().equals("switch") ? "closed" : "on";
        boolean now = Boolean.parseBoolean(c.property(key));
        doc.updateComponent(c.withProperty(key, Boolean.toString(!now)));
    }

    private void addRoute(Point to) {
        Point last = wirePoints.getLast();
        if (last.equals(to)) return;
        if (last.x() != to.x() && last.y() != to.y()) wirePoints.add(new Point(to.x(), last.y()));
        wirePoints.add(to);
    }

    private void finishWire() {
        if (wirePoints != null && wirePoints.size() >= 2) {
            Wire w = Wire.route(wirePoints);
            if (w != null) doc.edit(c -> c.wires().add(w));
        }
        wirePoints = null;
        wireByDrag = false;
        if (tool == Tool.WIRE && !stickyWireTool) {
            tool = Tool.SELECT;
            setCursor(Cursor.DEFAULT);
            toolListener.run();
        }
        redraw();
    }

    /** Cancels any wire, placement or drag in progress. */
    boolean cancelOperation() {
        boolean any = wirePoints != null || tool != Tool.SELECT || band != null || dragging || panning;
        if (dragBase != null) {
            if (dragging) {
                doc.preview(dragBase);
                doc.select(dragParts, dragWires);
            }
            dragBase = null;
        }
        dragging = false;
        lastDragDx = 0;
        lastDragDy = 0;
        pendingToggle = null;
        panning = false;
        panButton = null;
        wirePoints = null;
        wireByDrag = false;
        band = null;
        tool = Tool.SELECT;
        stickyWireTool = false;
        placeType = null;
        setCursor(Cursor.DEFAULT);
        toolListener.run();
        return any;
    }

    // ------------------------------------------------------------ mouse

    private Cursor toolCursor() { return tool == Tool.SELECT ? Cursor.DEFAULT : Cursor.CROSSHAIR; }

    /**
     * Space held down: dragging with any mouse button pans the view (like a hand tool).
     * @return when Space is let go, whether the view was panned while it was held
     */
    boolean setSpaceHeld(boolean held) {
        boolean panned = spacePanned;
        spaceHeld = held;
        spacePanned = false;
        if (!panning) setCursor(held ? Cursor.OPEN_HAND : toolCursor());
        if (!held && panning) {
            panning = false;
            panButton = null;
            setCursor(toolCursor());
        }
        return panned;
    }

    private void pressed(MouseEvent e) {
        requestFocus();
        double wx = worldX(e.getX()), wy = worldY(e.getY());
        Point gp = snap(e.getX(), e.getY());
        mouseGrid = gp;
        boolean panClick = e.getButton() == MouseButton.MIDDLE || (e.getButton() == MouseButton.SECONDARY && tool != Tool.WIRE);
        if ((spaceHeld || panClick) && dragBase == null && band == null && !wireByDrag) {
            if (!spaceHeld && e.getButton() == MouseButton.SECONDARY && tool == Tool.PLACE) {
                cancelOperation();
                redraw();
                return;
            }
            panning = true;
            panButton = e.getButton();
            panMouseX = e.getX();
            panMouseY = e.getY();
            setCursor(spaceHeld ? Cursor.CLOSED_HAND : Cursor.MOVE);
            return;
        }
        if (tool == Tool.WIRE && e.getButton() == MouseButton.SECONDARY) {
            if (wirePoints != null) finishWire();
            else {
                cancelOperation();
                redraw();
            }
            return;
        }
        if (e.getButton() != MouseButton.PRIMARY) return;
        switch (tool) {
            case PLACE -> {
                placePart(placeType, gp, placeRotation);
                if (!e.isShiftDown()) cancelOperation();
            }
            case WIRE -> {
                if (wirePoints == null) {
                    wirePoints = new ArrayList<>(List.of(gp));
                } else {
                    addRoute(gp);
                    if (e.getClickCount() >= 2 || isConnectionPoint(gp)) finishWire();
                }
            }
            case SELECT -> pressSelect(e, wx, wy, gp);
        }
        redraw();
    }

    private void pressSelect(MouseEvent e, double wx, double wy, Point gp) {
        Point pin = pinNear(wx, wy);
        if (pin != null) {
            wirePoints = new ArrayList<>(List.of(pin));
            wireByDrag = true;
            return;
        }
        Component hit = hitComponent(wx, wy);
        boolean toggleable = hit != null && (hit.type().equals("switch") || hit.type().equals("logic-switch"));
        pendingToggle = toggleable && !e.isShiftDown() ? hit : null;
        Wire wireHit = hit == null ? hitWire(wx, wy) : null;
        if (hit != null || wireHit != null) {
            Set<String> parts = new LinkedHashSet<>(doc.selectedParts());
            Set<Wire> wires = new LinkedHashSet<>(doc.selectedWires());
            boolean selected = hit != null ? parts.contains(hit.id()) : wires.contains(wireHit);
            boolean deselected = false;
            if (e.isShiftDown()) {
                if (hit != null) {
                    if (parts.remove(hit.id())) deselected = true;
                    else parts.add(hit.id());
                }
                if (wireHit != null) {
                    if (wires.remove(wireHit)) deselected = true;
                    else wires.add(wireHit);
                }
            } else if (!selected) {
                parts.clear();
                wires.clear();
                if (hit != null) parts.add(hit.id());
                else wires.add(wireHit);
            }
            doc.select(parts, wires);
            if (!deselected && (!parts.isEmpty() || !wires.isEmpty())) {
                dragBase = doc.circuit().copy();
                dragStart = gp;
                lastDragDx = 0;
                lastDragDy = 0;
                dragging = false;
                dragParts = parts;
                dragWires = wires;
            }
        } else {
            if (!e.isShiftDown()) doc.clearSelection();
            band = new double[] {e.getX(), e.getY(), e.getX(), e.getY()};
        }
    }

    private void dragged(MouseEvent e) {
        Point gp = snap(e.getX(), e.getY());
        mouseGrid = gp;
        if (panning) {
            if (spaceHeld) spacePanned = true;
            panX += e.getX() - panMouseX;
            panY += e.getY() - panMouseY;
            panMouseX = e.getX();
            panMouseY = e.getY();
            redraw();
            return;
        }
        if (wirePoints != null && wireByDrag) {
            redraw();
            return;
        }
        if (dragBase != null) {
            int dx = gp.x() - dragStart.x(), dy = gp.y() - dragStart.y();
            if (dx == lastDragDx && dy == lastDragDy) return;
            lastDragDx = dx;
            lastDragDy = dy;
            dragging = true;
            pendingToggle = null;
            if (dx == 0 && dy == 0) {
                doc.preview(dragBase);
                doc.select(dragParts, dragWires);
                return;
            }
            Circuit work = dragBase.copy();
            Edits.move(work, dragParts, dragWires, dx, dy);
            doc.preview(work);
            Set<Wire> moved = new LinkedHashSet<>();
            for (Wire w : dragWires) moved.add(w.translate(dx, dy));
            doc.select(dragParts, moved);
            return;
        }
        if (band != null) {
            band[2] = e.getX();
            band[3] = e.getY();
            redraw();
        }
    }

    private void released(MouseEvent e) {
        Point gp = snap(e.getX(), e.getY());
        if (panning && (e.getButton() == panButton || panButton == null)) {
            panning = false;
            panButton = null;
            setCursor(spaceHeld ? Cursor.OPEN_HAND : toolCursor());
            return;
        }
        if (e.getButton() != MouseButton.PRIMARY) return;
        if (wirePoints != null && wireByDrag) {
            if (!gp.equals(wirePoints.getFirst())) {
                addRoute(gp);
                finishWire();
            } else {
                // A click on a pin: keep drawing the wire with further clicks.
                wireByDrag = false;
                tool = Tool.WIRE;
                stickyWireTool = false;
                setCursor(Cursor.CROSSHAIR);
                toolListener.run();
            }
            redraw();
            return;
        }
        if (dragBase != null) {
            if (dragging && (lastDragDx != 0 || lastDragDy != 0)) {
                doc.commit();
            } else {
                if (dragging) doc.preview(dragBase);
                if (pendingToggle != null) toggle(pendingToggle);
            }
            dragBase = null;
            dragging = false;
            lastDragDx = 0;
            lastDragDy = 0;
            pendingToggle = null;
        }
        if (band != null) {
            double x0 = worldX(Math.min(band[0], band[2])), x1 = worldX(Math.max(band[0], band[2]));
            double y0 = worldY(Math.min(band[1], band[3])), y1 = worldY(Math.max(band[1], band[3]));
            Set<String> parts = new LinkedHashSet<>(e.isShiftDown() ? doc.selectedParts() : Set.of());
            Set<Wire> wires = new LinkedHashSet<>(e.isShiftDown() ? doc.selectedWires() : Set.of());
            for (Component c : doc.circuit().components()) {
                int[] b = Parts.get(c.type()).worldBounds(c);
                if (b[0] >= x0 && b[2] <= x1 && b[1] >= y0 && b[3] <= y1) parts.add(c.id());
            }
            for (Wire w : doc.circuit().wires()) {
                if (w.points().stream().allMatch(p -> p.x() >= x0 && p.x() <= x1 && p.y() >= y0 && p.y() <= y1)) wires.add(w);
            }
            band = null;
            doc.select(parts, wires);
        }
        redraw();
    }

    private void moved(MouseEvent e) {
        mouseInside = true;
        mouseGrid = snap(e.getX(), e.getY());
        status.accept(describe(worldX(e.getX()), worldY(e.getY())));
        if (tool != Tool.SELECT || wirePoints != null) redraw();
    }

    private void scrolled(ScrollEvent e) {
        if (e.getDeltaY() == 0) return;
        zoomAround(e.getX(), e.getY(), e.getDeltaY() > 0 ? 1.15 : 1 / 1.15);
        e.consume();
    }

    private void keyPressed(KeyEvent e) {
        if (e.isShortcutDown() || e.isAltDown()) return;
        switch (e.getCode()) {
            case ESCAPE -> {
                if (!cancelOperation()) doc.clearSelection();
                redraw();
            }
            case R -> rotateSelection();
            case W -> beginWireTool();
            case DELETE, BACK_SPACE -> deleteSelection();
            case ENTER -> {
                if (wirePoints != null) finishWire();
            }
            case LEFT -> moveSelection(-1, 0);
            case RIGHT -> moveSelection(1, 0);
            case UP -> moveSelection(0, -1);
            case DOWN -> moveSelection(0, 1);
            case PLUS, EQUALS, ADD -> zoomBy(1.25);
            case MINUS, SUBTRACT -> zoomBy(1 / 1.25);
            default -> {
                return;
            }
        }
        e.consume();
    }

    // ------------------------------------------------------------ live readings

    private CompiledCircuit liveCircuit() {
        return sim.matches(doc.revision()) ? sim.compiled() : null;
    }

    private Symbols.Readings readings() {
        CompiledCircuit cc = liveCircuit();
        Snapshot s = sim.latest();
        if (cc == null || s == null) return Symbols.NONE;
        Connectivity con = cc.connectivity();
        return new Symbols.Readings() {
            public Logic logic(Component c, int pin) { return s.logic(con.netOf(c.id(), pin)); }

            public double voltage(Component c, int pin) { return s.voltage(con.netOf(c.id(), pin)); }

            public double current(String id) { return s.current(id); }

            public Boolean switchOn(String id) { return s.switches().get(id); }
        };
    }

    private String describe(double wx, double wy) {
        CompiledCircuit cc = liveCircuit();
        Snapshot s = sim.latest();
        Component c = hitComponent(wx, wy);
        Wire w = c == null ? hitWire(wx, wy) : null;
        if (cc != null && s != null) {
            if (w != null) {
                int net = cc.connectivity().netOfWire(doc.circuit().wires().indexOf(w));
                return describeNet(cc, s, net);
            }
            if (c != null) {
                String text = c.id() + " — " + Parts.get(c.type()).name();
                if (c.type().equals(Parts.VOLTAGE_PROBE)) {
                    int net = cc.connectivity().netOf(c.id(), 0);
                    return text + ": " + Values.format(s.voltage(net), "V");
                }
                if (c.type().equals(Parts.LAMP)) {
                    Logic l = s.logic(cc.connectivity().netOf(c.id(), 0));
                    return l == null ? text : text + ": logic " + l.symbol();
                }
                double i = s.current(c.id());
                return Double.isNaN(i) ? text : text + ", current " + Values.format(i, "A");
            }
        }
        if (c != null) {
            return c.id() + " — " + Parts.get(c.type()).name()
                    + (c.type().contains("switch") ? " (click to switch)" : "");
        }
        return switch (tool) {
            case PLACE -> "Click to place. R rotates, Esc cancels, Shift+click places several.";
            case WIRE -> "Click to add corners; click a pin or wire to finish. Esc cancels.";
            default -> "Drag from a pin to draw a wire. Drag parts to move them. Scroll to zoom; hold Space and drag to pan.";
        };
    }

    private static String describeNet(CompiledCircuit cc, Snapshot s, int net) {
        String name = cc.netName(net);
        Logic l = s.logic(net);
        if (l != null) return "Wire on " + name + ": logic " + l.symbol();
        double v = s.voltage(net);
        return "Wire on node " + name + ": " + Values.format(v, "V");
    }

    // ------------------------------------------------------------ painting

    @Override
    protected void layoutChildren() {
        if (canvas.getWidth() != getWidth() || canvas.getHeight() != getHeight()) {
            canvas.setWidth(getWidth());
            canvas.setHeight(getHeight());
            redraw();
        }
    }

    void redraw() {
        GraphicsContext g = canvas.getGraphicsContext2D();
        paint(g, canvas.getWidth(), canvas.getHeight(), zoom, panX, panY);
    }

    private void paint(GraphicsContext g, double width, double height, double zoom, double panX, double panY) {
        double s = zoom * GRID;
        g.setTransform(new Affine());
        g.setFill(BACKGROUND);
        g.fillRect(0, 0, width, height);
        Circuit circuit = doc.circuit();
        Symbols.Readings r = readings();
        CompiledCircuit cc = liveCircuit();
        Snapshot snap = cc == null ? null : sim.latest();

        if (s >= 5) {
            g.setFill(GRID_DOT);
            int step = s < 10 ? 2 : 1;
            int gx0 = Math.floorDiv((int) Math.floor(-panX / s), step) * step;
            int gx1 = (int) Math.ceil((width - panX) / s);
            int gy0 = Math.floorDiv((int) Math.floor(-panY / s), step) * step;
            int gy1 = (int) Math.ceil((height - panY) / s);
            double dot = Math.max(1, zoom * 1.2);
            for (int gx = gx0; gx <= gx1; gx += step) {
                for (int gy = gy0; gy <= gy1; gy += step) {
                    g.fillRect(gx * s + panX - dot / 2, gy * s + panY - dot / 2, dot, dot);
                }
            }
        }

        // Wires
        Connectivity con = connectivity();
        List<Wire> wires = circuit.wires();
        g.setLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
        for (int i = 0; i < wires.size(); i++) {
            Wire w = wires.get(i);
            Color color = WIRE;
            double width2 = 2;
            if (snap != null) {
                Logic l = snap.logic(cc.connectivity().netOfWire(i));
                if (l == Logic.HIGH) {
                    color = Symbols.HIGH;
                    width2 = 3;
                } else if (l == Logic.X) {
                    color = Symbols.UNKNOWN;
                }
            }
            if (doc.isSelected(w)) color = SELECTED;
            g.setStroke(color);
            g.setLineWidth(Math.max(1, width2 * zoom * 0.8));
            g.setLineDashes(snap != null && snap.logic(cc.connectivity().netOfWire(i)) == Logic.Z ? new double[] {4, 4} : null);
            List<Point> pts = w.points();
            double[] xs = new double[pts.size()], ys = new double[pts.size()];
            for (int k = 0; k < pts.size(); k++) {
                xs[k] = pts.get(k).x() * s + panX;
                ys[k] = pts.get(k).y() * s + panY;
            }
            g.strokePolyline(xs, ys, xs.length);
        }
        g.setLineDashes((double[]) null);
        g.setFill(WIRE);
        double jr = Math.max(3, 3.5 * zoom);
        for (Point p : con.junctions()) g.fillOval(p.x() * s + panX - jr, p.y() * s + panY - jr, 2 * jr, 2 * jr);

        // Parts
        Set<Connectivity.PinRef> loose = con.unconnectedPins();
        for (Component c : circuit.components()) {
            boolean selected = doc.isSelected(c.id());
            boolean problem = highlighted.contains(c.id());
            Color ink = selected ? SELECTED : problem ? PROBLEM : INK;
            drawPart(g, c, r, ink, s, panX, panY, 1);
            if (problem || selected) {
                int[] b = Parts.get(c.type()).worldBounds(c);
                g.setStroke(problem ? PROBLEM : SELECTED);
                g.setLineWidth(1.5);
                g.setLineDashes(5, 4);
                g.strokeRect((b[0] - 0.4) * s + panX, (b[1] - 0.4) * s + panY, (b[2] - b[0] + 0.8) * s, (b[3] - b[1] + 0.8) * s);
                g.setLineDashes((double[]) null);
            }
            PartDef def = Parts.get(c.type());
            for (int i = 0; i < def.pins().size(); i++) {
                Point p = def.pinPosition(c, i);
                double px = p.x() * s + panX, py = p.y() * s + panY, pr = Math.max(2.5, 2.5 * zoom);
                if (loose.contains(new Connectivity.PinRef(c.id(), i))) {
                    g.setStroke(PROBLEM);
                    g.setLineWidth(1.2);
                    g.strokeOval(px - pr, py - pr, 2 * pr, 2 * pr);
                }
            }
            drawCaption(g, c, r, ink, s, panX, panY);
        }

        if (showVoltages && snap != null) drawNodeVoltages(g, cc, snap, s, panX, panY);

        // Ghost of the part being placed
        if (tool == Tool.PLACE && placeType != null && mouseInside) {
            Component ghost = new Component("?", placeType, mouseGrid.x(), mouseGrid.y(), placeRotation, Parts.get(placeType).defaultProperties());
            drawPart(g, ghost, Symbols.NONE, SELECTED, s, panX, panY, 0.55);
        }
        // Wire being drawn
        if (wirePoints != null) {
            List<Point> pts = new ArrayList<>(wirePoints);
            Point last = pts.getLast();
            if (!last.equals(mouseGrid)) {
                if (last.x() != mouseGrid.x() && last.y() != mouseGrid.y()) pts.add(new Point(mouseGrid.x(), last.y()));
                pts.add(mouseGrid);
            }
            g.setStroke(SELECTED);
            g.setLineWidth(Math.max(1, 2 * zoom * 0.8));
            g.setLineDashes(6, 4);
            double[] xs = new double[pts.size()], ys = new double[pts.size()];
            for (int k = 0; k < pts.size(); k++) {
                xs[k] = pts.get(k).x() * s + panX;
                ys[k] = pts.get(k).y() * s + panY;
            }
            g.strokePolyline(xs, ys, xs.length);
            g.setLineDashes((double[]) null);
            g.setFill(SELECTED);
            g.fillOval(mouseGrid.x() * s + panX - 4, mouseGrid.y() * s + panY - 4, 8, 8);
        }
        if (tool == Tool.WIRE && wirePoints == null && mouseInside) {
            g.setStroke(SELECTED);
            g.setLineWidth(1.5);
            g.strokeOval(mouseGrid.x() * s + panX - 5, mouseGrid.y() * s + panY - 5, 10, 10);
        }
        if (band != null) {
            g.setStroke(SELECTED);
            g.setFill(SELECTED.deriveColor(0, 1, 1, 0.08));
            g.setLineWidth(1);
            double x = Math.min(band[0], band[2]), y = Math.min(band[1], band[3]);
            double w = Math.abs(band[2] - band[0]), h = Math.abs(band[3] - band[1]);
            g.fillRect(x, y, w, h);
            g.strokeRect(x, y, w, h);
        }
        if (circuit.components().isEmpty() && circuit.wires().isEmpty()) {
            g.setFill(Color.web("#7a8291"));
            g.setFont(Font.font(15));
            g.setTextAlign(TextAlignment.CENTER);
            g.setTextBaseline(VPos.CENTER);
            g.fillText("Drag a part from the list on the left, or open an example from the File menu.",
                    width / 2, height / 2);
        }
    }

    private static void drawPart(GraphicsContext g, Component c, Symbols.Readings r, Color ink,
                                 double s, double panX, double panY, double alpha) {
        g.save();
        g.setGlobalAlpha(alpha);
        g.translate(c.x() * s + panX, c.y() * s + panY);
        g.scale(s, s);
        g.rotate(c.rotation() * 90);
        Symbols.draw(g, c, r, ink);
        g.restore();
    }

    private static void drawCaption(GraphicsContext g, Component c, Symbols.Readings r, Color ink,
                                    double s, double panX, double panY) {
        if (c.type().equals(Parts.GROUND)) return;
        int[] b = Parts.get(c.type()).worldBounds(c);
        String text = Symbols.caption(c, r);
        g.setFill(ink);
        g.setFont(Font.font(Math.max(9, 0.75 * s)));
        g.setTextBaseline(VPos.BOTTOM);
        if (b[2] - b[0] >= b[3] - b[1]) {
            g.setTextAlign(TextAlignment.CENTER);
            g.fillText(text, (b[0] + b[2]) / 2.0 * s + panX, (b[1] - 0.15) * s + panY);
        } else {
            g.setTextAlign(TextAlignment.LEFT);
            g.setTextBaseline(VPos.CENTER);
            g.fillText(text, (b[2] + 0.4) * s + panX, (b[1] + b[3]) / 2.0 * s + panY);
        }
    }

    private void drawNodeVoltages(GraphicsContext g, CompiledCircuit cc, Snapshot snap, double s, double panX, double panY) {
        Set<Integer> done = new HashSet<>();
        List<Wire> wires = doc.circuit().wires();
        double fontSize = Math.max(9, 0.65 * s);
        g.setFont(Font.font(fontSize));
        g.setTextAlign(TextAlignment.LEFT);
        g.setTextBaseline(VPos.BOTTOM);
        for (int i = 0; i < wires.size(); i++) {
            int net = cc.connectivity().netOfWire(i);
            if (!cc.isAnalog(net) || !done.add(net) || "ground".equals(cc.netName(net))) continue;
            Point a = wires.get(i).points().get(0), b = wires.get(i).points().get(1);
            double x = (a.x() + b.x()) / 2.0 * s + panX + 3, y = (a.y() + b.y()) / 2.0 * s + panY - 2;
            String text = Values.format(snap.voltage(net), "V");
            double boxH = fontSize * 1.25;
            double boxW = text.length() * fontSize * 0.62 + 4;
            g.setFill(Color.rgb(255, 255, 255, 0.8));
            g.fillRect(x - 2, y - boxH, boxW, boxH);
            g.setFill(Color.web("#6b4fbb"));
            g.fillText(text, x, y);
        }
    }
}
