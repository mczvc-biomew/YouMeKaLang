# YouMeKa Tetris (with T-Spins)

This is a playable Tetris-style game written in **YouMeKa Lang** and rendered through the project's LWJGL 3.3.6 Java interoperability layer. The game rules, board, piece queue, input handling, scoring, and T-spin detection are implemented in `examples/tetris.ymk`; Java is used only through GLFW/OpenGL for the window and rendering.

## Requirements

- Java 21
- Gradle
- A desktop session with OpenGL support
- The native libraries matching the host OS/architecture (selected by `build.gradle`)

## Run

From the project root:

```bash
gradle build
gradle run --args="examples/tetris.ymk"
```

The game requests an OpenGL 2.1 context so its compact renderer can use OpenGL's compatibility/immediate-mode API. It requires a real desktop window system; it will not open in a headless terminal/container.

Run the mechanics smoke test without opening a window:

```bash
gradle run --args="examples/tetris-logic-smoke.ymk"
```

The smoke test checks valid spawning, T-spin corner classification, single-line clearing, and piece rotation.

## Controls

| Key | Action |
|---|---|
| Left / A | Move left |
| Right / D | Move right |
| Down / S | Soft drop |
| Up / X | Rotate clockwise |
| Z | Rotate counter-clockwise |
| Space | Hard drop |
| C | Hold / swap piece (once per piece) |
| P | Pause / resume |
| R | Restart |

The window title displays the current state, score, lines, level, and the most recent clear type.

## Included mechanics

- 10 × 20 playfield and seven tetromino types
- Shuffled seven-piece bag and next-piece preview
- Hold slot, once per active piece
- Clockwise/counter-clockwise rotation with wall-kick attempts
- Ghost landing position, soft drop, hard drop, and a short lock delay
- Line clearing, level progression, combo counter, and back-to-back bonus
- T-spin and T-spin Mini recognition

### T-spin recognition

A T-spin is considered when the active T piece's last successful player manipulation was a rotation and at least three of the four diagonal pivot corners are occupied or outside the side/bottom of the board. It is classified as a full T-spin when both orientation-facing corners are occupied, or when the fifth kick test was used; otherwise it is classified as a T-spin Mini.

The game uses a compact SRS-inspired kick-test list rather than the complete official per-transition SRS kick tables. It is intended as a playable language demo and a foundation for further ruleset refinement, not as a tournament-accurate Guideline implementation.

### Scoring used by this demo

All base clear points are multiplied by the current level.

| Clear | Base points |
|---|---:|
| Single / Double / Triple / Tetris | 100 / 300 / 500 / 800 |
| T-spin no-line / Single / Double / Triple | 400 / 800 / 1200 / 1600 |
| T-spin Mini no-line / Single / Double | 100 / 200 / 400 |

A combo adds 50 × combo count × level after the first consecutive line clear. A back-to-back bonus multiplies qualifying difficult clears by 1.5. Soft drop awards 1 point per cell and hard drop awards 2 points per cell.

## Code organization

The game is intentionally a single `.ymk` script so you can explore the language's Java interop without implementing the gameplay in Java:

- `examples/tetris.ymk` — complete game
- `examples/tetris-logic-smoke.ymk` — headless rules smoke test
- `LWJGL.md` — LWJGL setup and Java interop notes

The script uses the existing `lwjgl.glfw.GLFW`, `lwjgl.opengl.GL`, and `lwjgl.opengl.GL11` package access. It also uses `defer` to ensure the window is destroyed before GLFW terminates.
