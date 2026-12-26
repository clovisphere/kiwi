// The layout every style shares. All text arrives as data and is never read as markup.
#let data = json(sys.inputs.data)

#let ink = rgb("#1c2117")
#let muted = rgb("#6b7265")
#let rule-color = rgb("#dfe3da")
#let small-size = 8.5pt
#let body-size = 10pt
#let title-size = 24pt
#let total-size = 28pt
#let margin = 20mm
#let gap = 9mm
#let radius = 3mm

#let multiline(lines) = lines.map(line => [#line]).join(linebreak())

#let label(body, fill: muted) = text(size: small-size, weight: "semibold", fill: fill, tracking: 0.8pt, upper(body))

// As tall as asked, unless that would make a wide logo wider than allowed.
#let logo(height, max-width) = context {
  let natural = image(data.logo, height: height)
  if measure(natural).width > max-width { image(data.logo, width: max-width) } else { natural }
}

#let brand(fill) = grid(
  columns: (auto, 1fr),
  column-gutter: 4mm,
  align: horizon,
  logo(18mm, 40mm),
  text(size: 14pt, weight: "bold", fill: fill, data.sender.name),
)

#let meta(fill, soft, number-fill) = align(right)[
  #text(size: title-size, weight: "bold", fill: fill)[#data.labels.invoice] \
  #if data.number != "" [ #text(weight: "semibold", fill: number-fill, data.number) \ ]
  #text(fill: soft)[#data.labels.issued #data.date]
  #if data.po != "" [ \ #text(fill: soft)[#data.labels.po#data.po]]
]

#let header(fill, soft, number-fill) = grid(
  columns: (1fr, auto),
  column-gutter: 8mm,
  align: (left + horizon, right + top),
  brand(fill),
  meta(fill, soft, number-fill),
)

#let total-due(fill, soft, pill-fill, pill-text) = grid(
  columns: (1fr, auto),
  align: (left + horizon, right + horizon),
  stack(
    spacing: 3mm,
    label(data.labels.at("total-due"), fill: soft),
    text(size: total-size, weight: "bold", fill: fill, data.total),
  ),
  box(fill: pill-fill, radius: 100pt, inset: (x: 5mm, y: 3mm), text(weight: "semibold", fill: pill-text)[#data.labels.due #data.due-date]),
)

#let parties(theme) = grid(
  columns: (1fr, 1fr),
  column-gutter: 10mm,
  ..((data.labels.from, data.sender), (data.labels.to, data.client)).map(((title, who)) => [
    #label(title, fill: theme.accent) \
    #text(weight: "bold", size: 11pt, who.name) \
    #text(size: 9pt, fill: muted, multiline(who.lines))
  ]),
)

#let items(theme) = table(
  columns: (1fr, auto, auto, auto),
  align: (left, right, right, right),
  inset: (x: 3mm, y: 3.2mm),
  fill: (_, y) => if y == 0 { theme.head-fill },
  stroke: (_, y) => (bottom: if y == 0 { theme.head-rule } else { 0.5pt + rule-color }),
  table.header(..(data.labels.description, data.labels.qty, data.labels.price, data.labels.amount).map(title => label(title, fill: theme.head-text))),
  ..data.items.map(item => ([#item.description], [#item.qty], [#item.price], text(weight: "semibold", item.amount))).flatten(),
)

#let totals(theme) = {
  let rows = ((data.labels.subtotal, data.subtotal),)
  if data.discount != none { rows.push((data.discount.label, data.discount.amount)) }
  if data.tax != none { rows.push((data.tax.label, data.tax.amount)) }
  block(breakable: false, width: 100%, align(right, block(width: 80mm)[
    #grid(
      columns: (1fr, auto),
      inset: (x: 3mm, y: 1.6mm),
      align: (left, right),
      ..rows.map(((name, amount)) => (text(fill: muted, name), [#amount])).flatten(),
    )
    #v(1mm)
    #block(width: 100%, inset: (x: 3mm, y: 3.5mm), radius: theme.total-radius, fill: theme.total-fill, stroke: theme.total-stroke)[
      #set text(weight: "bold", size: 12pt, fill: theme.total-text)
      #data.labels.at("total-due") #h(1fr) #data.total
    ]
  ]))
}

#let payment-row(row) = if row.label == none {
  (grid.cell(colspan: 2, [#row.value]),)
} else {
  (text(fill: muted, row.label), text(weight: "medium", row.value))
}

// One container per method of payment, two to a row, labels and values in columns.
#let payment(theme) = {
  label(data.labels.payment, fill: theme.accent)
  v(-1mm)
  grid(
    columns: (1fr, 1fr),
    column-gutter: 4mm,
    row-gutter: 4mm,
    ..data.payment.map(method => grid.cell(
      breakable: method.rows.len() > 30,
      fill: theme.panel-fill,
      stroke: theme.panel-stroke,
      inset: 4mm,
      {
        if theme.tick != none {
          place(left + top, dx: -4mm, rect(width: 1.2mm, height: 4mm, radius: 0.6mm, fill: theme.tick))
        }
        if method.title != none {
          block(below: 3mm, width: 100%, inset: (bottom: 2mm), stroke: (bottom: 0.5pt + rule-color), text(weight: "bold", method.title))
        }
        grid(
          columns: (26mm, 1fr),
          column-gutter: 2mm,
          row-gutter: 2.2mm,
          ..method.rows.map(payment-row).flatten(),
        )
      },
    )),
  )
}

// Short extras stay together; long ones must flow onto the next page, or their end is lost.
#let long = data.note.len() + data.payment.map(method => method.rows.len() + 3).sum(default: 0) > 30

#let extras(theme) = block(breakable: long, {
  if data.payment.len() > 0 { block(below: 7mm, payment(theme)) }
  if data.note.len() > 0 {
    block[#label(data.labels.notes, fill: theme.accent) \ #multiline(data.note)]
  }
})

#let invoice(theme, top) = {
  set document(title: if data.number != "" { data.number } else { data.labels.invoice })
  set page(
    paper: "a4",
    margin: (top: margin, x: margin, bottom: 24mm),
    background: theme.background,
    footer: context {
      set text(size: 7.5pt, fill: muted)
      let pages = counter(page).final().first()
      line(length: 100%, stroke: 0.5pt + rule-color)
      v(-1.5mm)
      grid(
        columns: (1fr, auto),
        [#if data.number != "" [#data.number · ]#data.sender.name],
        if pages > 1 [#data.labels.page #counter(page).get().first() #data.labels.of #pages] else [#data.sender.email],
      )
    },
    foreground: if data.void {
      rotate(-30deg, text(size: if data.labels.void.len() > 4 { 90pt } else { 130pt }, weight: "bold", fill: rgb(200, 30, 30, 90), data.labels.void))
    },
  )
  set text(font: "Inter", size: body-size, fill: ink)
  set par(leading: 0.65em)

  top
  v(gap)
  parties(theme)
  v(gap)
  items(theme)
  totals(theme)
  v(gap)
  extras(theme)
}
