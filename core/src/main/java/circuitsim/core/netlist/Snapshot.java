package circuitsim.core.netlist;

import circuitsim.engine.digital.Logic;

import java.util.Map;

public record Snapshot(double time, double[] netVoltage, Logic[] netLogic,
                       Map<String, Double> currents, Map<String, Boolean> switches) {
    public Snapshot {
        netVoltage = netVoltage.clone();
        netLogic = netLogic.clone();
        currents = Map.copyOf(currents);
        switches = Map.copyOf(switches);
    }

    @Override
    public double[] netVoltage() { return netVoltage.clone(); }

    @Override
    public Logic[] netLogic() { return netLogic.clone(); }

    public double voltage(int net) { return netVoltage[net]; }

    public Logic logic(int net) { return netLogic[net]; }

    public double current(String componentId) { return currents.getOrDefault(componentId, Double.NaN); }
}
