// Kiwi green accent. The default.
#import "common.typ": *

#let green = rgb("#4f7f0f")
#let tint = rgb("#f4f8ea")
#let pale = rgb("#e4f0cf")

#let theme = (
  accent: green,
  head-fill: none,
  head-text: muted,
  head-rule: 1.2pt + ink,
  total-fill: tint,
  total-radius: radius,
  total-stroke: none,
  total-text: green,
  panel-fill: tint,
  panel-stroke: none,
  tick: green,
  // a strip of colour along the top edge
  background: place(top, rect(width: 100%, height: 2.5mm, fill: green)),
)

#invoice(theme, {
  header(ink, muted, green)
  v(gap)
  block(width: 100%, inset: 7mm, radius: radius, fill: green, total-due(white, pale, white, rgb("#3d630b")))
})
