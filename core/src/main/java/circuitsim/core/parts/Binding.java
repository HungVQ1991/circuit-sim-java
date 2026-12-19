package circuitsim.core.parts;

import circuitsim.engine.Simulator;
import circuitsim.engine.analog.AnalogElement;

public interface Binding {
    Binding NONE = new Binding() {};

    default AnalogElement measured() { return null; }

    default boolean toggleable() { return false; }

    default void toggle(Simulator sim) {}

    default boolean isOn() { return false; }
}
