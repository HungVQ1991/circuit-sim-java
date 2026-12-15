package circuitsim.app;

import circuitsim.core.model.Component;
import circuitsim.core.parts.PartDef;
import circuitsim.core.parts.Parts;
import circuitsim.core.parts.Values;
import circuitsim.engine.digital.Logic;
import javafx.geometry.Point2D;
import javafx.geometry.VPos;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.ArcType;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;
import javafx.scene.transform.Affine;

/**
 * Draws part symbols. The graphics context is already set to the part's local frame: one unit is one grid
 * step, the origin is the part's origin and the part's rotation is applied. Text is always drawn upright.
 */
final class Symbols {
    /** Live values to show on symbols while simulating; all methods may return null/NaN when not running. */
    interface Readings {
        Logic logic(Component c, int pin);

        double voltage(Component c, int pin);

        double current(String componentId);

        Boolean switchOn(String componentId);
    }

    static final Readings NONE = new Readings() {
        public Logic logic(Component c, int pin) { return null; }

        public double voltage(Component c, int pin) { return Double.NaN; }

        public double current(String id) { return Double.NaN; }

        public Boolean switchOn(String id) { return null; }
    };

    static final Color LAMP_ON = Color.web("#f5c400");
    static final Color HIGH = Color.web("#1f9d55");
    static final Color UNKNOWN = Color.web("#d64545");

    private Symbols() {}

    static void draw(GraphicsContext g, Component c, Readings r, Color ink) {
        PartDef def = Parts.get(c.type());
        g.setStroke(ink);
        g.setFill(ink);
        g.setLineWidth(0.1);
        switch (c.type()) {
            case "resistor" -> resistor(g);
            case "capacitor" -> capacitor(g);
            case "inductor" -> inductor(g);
            case "dc-voltage" -> {
                sourceCircle(g);
                plusMinus(g);
            }
            case "ac-voltage" -> {
                sourceCircle(g);
                g.beginPath();
                for (int i = 0; i <= 20; i++) {
                    double x = 1.4 + 1.2 * i / 20.0, y = -0.4 * Math.sin(2 * Math.PI * i / 20.0);
                    if (i == 0) g.moveTo(x, y);
                    else g.lineTo(x, y);
                }
                g.stroke();
                plusMinus(g);
            }
            case Parts.GROUND -> {
                g.strokeLine(0, 0, 0, 1);
                g.strokeLine(-0.8, 1, 0.8, 1);
                g.strokeLine(-0.5, 1.35, 0.5, 1.35);
                g.strokeLine(-0.2, 1.7, 0.2, 1.7);
            }
            case "switch" -> {
                Boolean on = r.switchOn(c.id());
                boolean closed = on != null ? on : Boolean.parseBoolean(c.property("closed"));
                g.strokeLine(0, 0, 1, 0);
                g.strokeLine(3, 0, 4, 0);
                g.strokeOval(0.85, -0.15, 0.3, 0.3);
                g.strokeOval(2.85, -0.15, 0.3, 0.3);
                if (closed) g.strokeLine(1.1, -0.1, 2.9, -0.1);
                else g.strokeLine(1.1, -0.1, 2.7, -1.0);
                label(g, closed ? "on" : "off", 2, 0.8, 0.6, ink);
            }
            case "diode" -> diode(g);
            case Parts.LED -> {
                double i = r.current(c.id());
                boolean lit = i > 1e-3;
                if (lit) {
                    double brightness = Math.min(1, i / 0.01);
                    g.setFill(ledColor(c.property("color")).deriveColor(0, 1, 1, 0.35 + 0.65 * brightness));
                    g.fillOval(1.0, -1.0, 2.0, 2.0);
                    g.setFill(ink);
                }
                diode(g);
                double len = lit ? 0.9 : 0.5;
                g.strokeLine(2.0, -0.7, 2.0 + len * 0.6, -0.7 - len);
                g.strokeLine(2.5, -0.5, 2.5 + len * 0.6, -0.5 - len);
            }
            case "opamp" -> {
                g.strokePolygon(new double[] {0.6, 0.6, 3.6}, new double[] {-2, 2, 0}, 3);
                g.strokeLine(0, -1, 0.6, -1);
                g.strokeLine(0, 1, 0.6, 1);
                g.strokeLine(3.6, 0, 4, 0);
                g.strokeLine(0.9, -1, 1.5, -1);
                g.strokeLine(1.2, -1.3, 1.2, -0.7);
                g.strokeLine(0.9, 1, 1.5, 1);
            }
            case Parts.AMMETER -> {
                sourceCircle(g);
                label(g, "A", 2, 0, 1.0, ink);
            }
            case Parts.VOLTAGE_PROBE -> {
                g.strokeLine(0, 0, 0.8, -0.8);
                g.strokeOval(0.7, -1.9, 1.2, 1.2);
                label(g, "V", 1.3, -1.3, 0.8, ink);
            }
            case "and" -> andGate(g);
            case "or", "xor" -> orGate(g, c.type().equals("xor"));
            case "not", "buffer" -> {
                g.strokeLine(0, 0, 1, 0);
                g.strokePolygon(new double[] {1, 1, 3.2}, new double[] {-1, 1, 0}, 3);
                if (c.type().equals("not")) {
                    g.strokeOval(3.2, -0.2, 0.4, 0.4);
                    g.strokeLine(3.6, 0, 4, 0);
                } else {
                    g.strokeLine(3.2, 0, 4, 0);
                }
            }
            case "logic-switch" -> {
                Boolean on = r.switchOn(c.id());
                boolean high = on != null ? on : Boolean.parseBoolean(c.property("on"));
                g.setFill(high ? HIGH.deriveColor(0, 1, 1, 0.25) : Color.TRANSPARENT);
                g.fillRoundRect(-1, -1, 2, 2, 0.5, 0.5);
                g.setFill(ink);
                g.strokeRoundRect(-1, -1, 2, 2, 0.5, 0.5);
                g.strokeLine(1, 0, 2, 0);
                label(g, high ? "1" : "0", 0, 0, 1.2, ink);
            }
            case "clock" -> {
                g.strokeRoundRect(-1, -1, 2, 2, 0.5, 0.5);
                g.strokeLine(1, 0, 2, 0);
                g.strokePolyline(new double[] {-0.6, -0.6, 0, 0, 0.6, 0.6}, new double[] {0.4, -0.4, -0.4, 0.4, 0.4, -0.4}, 6);
            }
            case Parts.LAMP -> {
                Logic v = r.logic(c, 0);
                g.strokeLine(0, 0, 0.5, 0);
                if (v == Logic.HIGH) {
                    g.setFill(LAMP_ON);
                    g.fillOval(0.5, -1, 2, 2);
                    for (int k = 0; k < 8; k++) {
                        double a = Math.PI * k / 4;
                        g.strokeLine(1.5 + 1.15 * Math.cos(a), 1.15 * Math.sin(a), 1.5 + 1.45 * Math.cos(a), 1.45 * Math.sin(a));
                    }
                    g.setFill(ink);
                }
                g.strokeOval(0.5, -1, 2, 2);
                if (v != null) label(g, String.valueOf(v.symbol()), 1.5, 0, 1.0, ink);
            }
            case "dff", "jkff" -> box(g, def, ink);
            default -> g.strokeRect(def.bounds()[0], def.bounds()[1],
                    def.bounds()[2] - def.bounds()[0], def.bounds()[3] - def.bounds()[1]);
        }
    }

    private static Color ledColor(String name) {
        return switch (name == null ? "red" : name) {
            case "green" -> Color.LIMEGREEN;
            case "yellow" -> Color.GOLD;
            case "blue" -> Color.DODGERBLUE;
            case "white" -> Color.LIGHTGRAY;
            default -> Color.RED;
        };
    }

    private static void leads(GraphicsContext g, double from, double to) {
        g.strokeLine(0, 0, from, 0);
        g.strokeLine(to, 0, 4, 0);
    }

    private static void resistor(GraphicsContext g) {
        leads(g, 1, 3);
        double[] xs = {1, 1.17, 1.5, 1.83, 2.17, 2.5, 2.83, 3};
        double[] ys = {0, -0.4, 0.4, -0.4, 0.4, -0.4, 0.4, 0};
        g.strokePolyline(xs, ys, xs.length);
    }

    private static void capacitor(GraphicsContext g) {
        leads(g, 1.75, 2.25);
        g.strokeLine(1.75, -0.8, 1.75, 0.8);
        g.strokeLine(2.25, -0.8, 2.25, 0.8);
    }

    private static void inductor(GraphicsContext g) {
        leads(g, 1, 3);
        for (int k = 0; k < 4; k++) g.strokeArc(1 + 0.5 * k, -0.25, 0.5, 0.5, 0, 180, ArcType.OPEN);
    }

    private static void sourceCircle(GraphicsContext g) {
        leads(g, 1, 3);
        g.strokeOval(1, -1, 2, 2);
    }

    private static void plusMinus(GraphicsContext g) {
        g.setLineWidth(0.07);
        g.strokeLine(0.35, -0.6, 0.75, -0.6);
        g.strokeLine(0.55, -0.8, 0.55, -0.4);
        g.strokeLine(3.25, -0.6, 3.65, -0.6);
        g.setLineWidth(0.1);
    }

    private static void diode(GraphicsContext g) {
        leads(g, 1.5, 2.5);
        g.fillPolygon(new double[] {1.5, 1.5, 2.5}, new double[] {-0.6, 0.6, 0}, 3);
        g.strokeLine(2.5, -0.6, 2.5, 0.6);
    }

    private static void andGate(GraphicsContext g) {
        g.strokeLine(0, -1, 1, -1);
        g.strokeLine(0, 1, 1, 1);
        g.beginPath();
        g.moveTo(1, -1.5);
        g.lineTo(2, -1.5);
        g.arcTo(3.5, -1.5, 3.5, 0, 1.5);
        g.arcTo(3.5, 1.5, 2, 1.5, 1.5);
        g.lineTo(1, 1.5);
        g.closePath();
        g.stroke();
        g.strokeLine(3.5, 0, 4, 0);
    }

    private static void orGate(GraphicsContext g, boolean exclusive) {
        g.strokeLine(0, -1, 1.35, -1);
        g.strokeLine(0, 1, 1.35, 1);
        g.beginPath();
        g.moveTo(1, -1.5);
        g.quadraticCurveTo(1.6, 0, 1, 1.5);
        g.quadraticCurveTo(2.8, 1.5, 3.5, 0);
        g.quadraticCurveTo(2.8, -1.5, 1, -1.5);
        g.closePath();
        g.stroke();
        if (exclusive) {
            g.beginPath();
            g.moveTo(0.6, -1.5);
            g.quadraticCurveTo(1.2, 0, 0.6, 1.5);
            g.stroke();
        }
        g.strokeLine(3.5, 0, 4, 0);
    }

    private static void box(GraphicsContext g, PartDef def, Color ink) {
        int[] b = def.bounds();
        g.strokeRect(1, b[1], 3, b[3] - b[1]);
        for (int i = 0; i < def.pins().size(); i++) {
            var p = def.pins().get(i);
            boolean left = p.x() == 0;
            g.strokeLine(p.x(), p.y(), left ? 1 : 4, p.y());
            String name = p.name();
            if (name.equals("CLK")) {
                g.strokePolyline(new double[] {1, 1.35, 1}, new double[] {p.y() - 0.3, p.y(), p.y() + 0.3}, 3);
                name = "";
            }
            label(g, name, left ? 1.6 : 3.4, p.y(), 0.6, ink);
        }
        label(g, def.id().equals("dff") ? "D FF" : "JK FF", 2.5, b[3] - 0.5, 0.55, ink);
    }

    /** Draws text centred at a local point, upright and at a size given in grid units. */
    static void label(GraphicsContext g, String text, double x, double y, double size, Color color) {
        if (text == null || text.isEmpty()) return;
        Affine t = g.getTransform();
        Point2D p = t.transform(x, y);
        double scale = Math.hypot(t.getMxx(), t.getMyx());
        g.save();
        g.setTransform(new Affine());
        g.setFill(color);
        g.setFont(Font.font("System", FontWeight.NORMAL, Math.max(7, size * scale)));
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.CENTER);
        g.fillText(text, p.getX(), p.getY());
        g.restore();
    }

    /** Short text shown beside a part: its value, or a live reading for meters. */
    static String caption(Component c, Readings r) {
        PartDef def = Parts.get(c.type());
        return switch (c.type()) {
            case Parts.VOLTAGE_PROBE -> c.id() + " " + Values.format(r.voltage(c, 0), "V");
            case Parts.AMMETER -> c.id() + " " + Values.format(r.current(c.id()), "A");
            default -> {
                if (def.mainValue() == null) yield c.id();
                String v = c.property(def.mainValue());
                var p = def.property(def.mainValue());
                if (p.kind() == circuitsim.core.parts.PropertyDef.Kind.CHOICE) yield c.id() + " " + v;
                yield c.id() + " " + (v == null ? "" : v.strip()) + (p.unit().isEmpty() || v == null || endsWithUnit(v, p.unit()) ? "" : p.unit());
            }
        };
    }

    private static boolean endsWithUnit(String v, String unit) {
        String s = v.strip();
        return s.endsWith(unit) || (unit.equals("Ω") && s.toLowerCase().endsWith("ohm"));
    }
}
