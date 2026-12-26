// Black and white, made to print well.
#import "common.typ": *

#let theme = (
  accent: ink,
  head-fill: none,
  head-text: ink,
  head-rule: 1.2pt + ink,
  total-fill: none,
  total-radius: 0pt,
  total-stroke: (top: 1.2pt + ink),
  tick: none,
  background: none,
  panel-fill: none,
  panel-stroke: 0.8pt + ink,
  total-text: ink,
)

#invoice(theme, {
  header(ink, muted, ink)
  v(gap)
  block(width: 100%, inset: (y: 5mm), stroke: (top: 1.2pt + ink, bottom: 0.5pt + ink), total-due(ink, muted, none, ink))
})
