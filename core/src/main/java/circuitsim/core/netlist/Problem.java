package circuitsim.core.netlist;

import java.util.List;

public record Problem(Severity severity, String message, String hint, List<String> componentIds) {
    public enum Severity { ERROR, WARNING }

    public Problem {
        componentIds = List.copyOf(componentIds);
    }

    public static Problem error(String message, String hint, List<String> ids) {
        return new Problem(Severity.ERROR, message, hint, ids);
    }

    public static Problem warning(String message, String hint, List<String> ids) {
        return new Problem(Severity.WARNING, message, hint, ids);
    }

    public boolean isError() { return severity == Severity.ERROR; }
}
