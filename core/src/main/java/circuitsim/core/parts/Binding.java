package circuitsim.core.parts;

import circuitsim.engine.Simulator;
import circuitsim.engine.analog.AnalogElement;

/** Links a placed part to the engine elements built for it, for readings and toggling. */
public interface Binding {
    Binding NONE = new Binding() {};

    /** Element whose current is shown for this part, or null. */
    default AnalogElement measured() { return null; }

    /** True for parts the user can click to switch while the simulation runs. */
    default boolean toggleable() { return false; }

    default void toggle(Simulator sim) {}

    /** Current position of a toggleable part. */
    default boolean isOn() { return false; }
}
