# CircuitSim

A desktop app where students draw analog and digital circuits and watch them run.
Java 25 + JavaFX 25, works offline on Windows, macOS and Linux.

## Run it

```bash
./gradlew :app:run
```

Gradle downloads a Java 25 toolchain automatically if one is not installed (any JDK 17+ can start Gradle).

Other tasks:

| Command | What it does |
|---|---|
| `./gradlew build` | Compiles everything and runs all tests |

## Project layout

| Module | Contents | Depends on |
|---|---|---|
| `engine` | Simulation engine, no UI: MNA analog solver (dense LU, backward-Euler companion models, Newton-Raphson with junction limiting, step halving), event-driven 4-state logic engine (0, 1, X, Z) | — |
| `core` | Circuit model (immutable parts and wires), part catalogue (`Parts`), connectivity and pre-run checks (`CircuitCompiler`), editing operations | engine |
| `app` | JavaFX window: palette, schematic canvas, properties, problems, background simulation thread | core |

### Adding a part

1. If it needs new behaviour, subclass `AnalogElement` or `DigitalElement` in `engine` (the solver does not change).
2. Register a `PartDef` in `core/.../parts/Parts.java`: pins, properties with validation, and how to build engine elements.
3. Draw its symbol in `app/.../Symbols.java`.

## What is implemented

- **Editor**: categorized palette (click to place, snaps to grid), right-angle wires (drag from a pin, or `W` and click), visible junction dots, unconnected pins marked, moving/rotating keeps connections, value entry with `4.7k`, `10u`, `2M` and clear errors, multi-select, rotate, zoom, pan.
- **Analog**: R, C, L, DC/AC voltage sources, switch, ground, diode, LED, ideal op-amp (saturating at its rails); DC operating point and transient analysis (backward Euler).
- **Digital**: AND, OR, XOR, NOT, buffer, logic switch, clock, lamp, D and JK flip-flops; floating inputs give X; zero-delay loops are detected.
- **Viewing**: live values on probes, hover any wire for its voltage, node voltage labels, readings panel per part.
- **Safety**: checks before running (missing ground, floating nodes, shorted or parallel sources, analog wired to logic, invalid values) with the part highlighted; non-convergence stops safely with a suggested fix.

## Shortcuts

| Key | Action |
|---|---|
| Space (tap) | Run / pause |
| Space (hold) + drag | Pan the schematic (right- or middle-drag also pans) |
| R | Rotate selection (or the part being placed) |
| W | Wire tool |
| Delete | Delete selection |
| Arrow keys | Nudge selection |
| Esc | Cancel the current action |
