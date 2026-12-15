package circuitsim.core.parts;

import circuitsim.engine.analog.AnalogElement;
import circuitsim.engine.digital.DigitalElement;

/** What a part needs to turn itself into engine elements. */
public interface BuildContext {
    /** Component id, used as the element name in messages. */
    String name();

    /** Analog node index of a pin (0 = ground). */
    int node(int pin);

    /** Digital net index of a pin, or -1 if the pin is not connected. */
    int net(int pin);

    /** Parsed numeric property (already validated). */
    double number(String key);

    boolean flag(String key);

    String text(String key);

    void add(AnalogElement e);

    void add(DigitalElement e);
}
