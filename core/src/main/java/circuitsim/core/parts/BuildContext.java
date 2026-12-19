package circuitsim.core.parts;

import circuitsim.engine.analog.AnalogElement;
import circuitsim.engine.digital.DigitalElement;

public interface BuildContext {
    String name();

    int node(int pin);

    int net(int pin);

    double number(String key);

    boolean flag(String key);

    String text(String key);

    void add(AnalogElement e);

    void add(DigitalElement e);
}
