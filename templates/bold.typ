// A full-colour header band.
#import "common.typ": *

#let forest = rgb("#1f2a14")
#let lime = rgb("#b5dd4a")
#let pale = rgb("#dfe8cc")

#let theme = (
  accent: rgb("#4f7f0f"),
  head-fill: forest,
  head-text: white,
  head-rule: 2pt + lime,
  total-fill: lime,
  total-radius: radius,
  total-stroke: none,
  tick: none,
  background: none,
  panel-fill: rgb("#f1f4ea"),
  panel-stroke: (top: 2pt + lime),
  total-text: forest,
)

#invoice(theme, block(
  width: 100%,
  fill: forest,
  outset: (x: margin, top: margin),
  inset: (bottom: 8mm),
  {
    // the logo sits on white so that any logo stays visible on the dark band
    grid(
      columns: (1fr, auto),
      column-gutter: 8mm,
      align: (left + horizon, right + top),
      grid(
        columns: (auto, 1fr),
        column-gutter: 4mm,
        align: horizon,
        box(fill: white, radius: 2mm, inset: 2mm, logo(16mm, 36mm)),
        text(size: 14pt, weight: "bold", fill: white, data.sender.name),
      ),
      meta(white, pale, lime),
    )
    v(gap)
    total-due(lime, pale, rgb("#2f3d20"), white)
  },
))
