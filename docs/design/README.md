# Design sources

The app is built from the 79 boards of the "Akkhor Reader screens"
canvas (claude.ai/artifact/JYz5CbbU9rR1ueuhyr6kmL). A local copy of every
board (`design/boards/<id>-<name>.html`, plus `canvas.json`) is kept
outside git. Each board is an HTML page drawn with the shared CSS kit:
read its markup for sizes, colours (CSS variables from F01), spacing,
copy, states and notes.

- `screen-spec.md`: the index of every board with the one thing a
  developer must not miss, and the lead decisions that override earlier
  rules (read these first).
- `design-answers.md`: final reading theme colours, highlight and link
  colours, placeholder covers, where the PDF Page/Reflow switch lives,
  figure zoom, the font-pack hint.

Foundation boards: F01 Tokens, F02 Materials, F03 Components, F04 Icons,
F05 Motion. Every other board uses only what these define.

Board groups: O onboarding, L library and search, A archive, R reader, S
reader sheets and share, N notes, T settings, X states and edge cases.
