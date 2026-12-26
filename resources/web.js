// The little that HTML cannot do by itself.
const form = document.getElementById('invoice');
if (form) {
  const items = document.getElementById('items');
  const preview = document.getElementById('preview');
  let timer;
  let shown;

  // Show the real PDF a moment after typing stops. A half-filled form keeps the last good one.
  const refresh = () => {
    clearTimeout(timer);
    timer = setTimeout(async () => {
      const response = await fetch('/preview', { method: 'POST', body: new URLSearchParams(new FormData(form)) });
      if (!response.ok) return;
      if (shown) URL.revokeObjectURL(shown);
      shown = URL.createObjectURL(await response.blob());
      preview.contentWindow.location.replace(`${shown}#toolbar=0&navpanes=0`);
    }, 900);
  };

  const addRow = () => {
    const row = items.firstElementChild.cloneNode(true);
    row.querySelectorAll('input, select').forEach((field) => { field.value = ''; });
    items.append(row);
    return row;
  };

  const emptyRow = () =>
    [...items.children].find((row) => [...row.querySelectorAll('input')].every((field) => !field.value)) || addRow();

  document.getElementById('add').addEventListener('click', () => addRow().querySelector('input').focus());

  items.addEventListener('click', (event) => {
    if (!event.target.classList.contains('remove')) return;
    if (items.children.length > 1) event.target.parentElement.remove();
    else items.firstElementChild.querySelectorAll('input').forEach((field) => { field.value = ''; });
    refresh();
  });

  document.getElementById('recent').addEventListener('click', (event) => {
    const used = event.target.dataset;
    if (!used.description) return;
    const row = emptyRow();
    row.querySelector('[name=item-description]').value = used.description;
    row.querySelector('[name=item-unit]').value = used.unit;
    // a price in another currency would be wrong here
    row.querySelector('[name=item-price]').value = used.currency === form.currency.value ? used.price : '';
    row.querySelector('[name=item-qty]').focus();
    refresh();
  });

  form['client-id'].addEventListener('change', async () => {
    const recent = await (await fetch(`/clients/${form['client-id'].value}/recent`)).json();
    form.currency.value = recent.currency;
    form.lang.value = recent.lang;
    const box = document.getElementById('recent');
    box.replaceChildren();
    if (recent.items.length) box.append('🧠 Used recently:');
    for (const item of recent.items) {
      const button = document.createElement('button');
      button.type = 'button';
      Object.assign(button.dataset, { description: item.description, unit: item.unit || '', price: item.price, currency: item.currency });
      button.textContent = `${item.description} · ${item.currency} ${item.price}`;
      box.append(button);
    }
    refresh();
  });

  form.addEventListener('input', refresh);
  form.addEventListener('submit', (event) => {
    // one click, one invoice
    if (event.submitter && event.submitter.classList.contains('primary')) {
      setTimeout(() => { event.submitter.disabled = true; });
    }
  });
  window.addEventListener('pageshow', () => form.querySelector('.primary').removeAttribute('disabled'));
  refresh();
}

const file = document.getElementById('logo-file');
if (file) {
  file.addEventListener('change', () => {
    const reader = new FileReader();
    reader.onload = () => {
      file.form['logo-name'].value = file.files[0].name;
      file.form['logo-data'].value = reader.result.split(',')[1];
    };
    reader.readAsDataURL(file.files[0]);
  });
}

const method = document.getElementById('add-method');
if (method) {
  method.addEventListener('change', () => {
    const fields = (method.selectedOptions[0].dataset.fields || '').split('|').filter(Boolean);
    document.getElementById('method-fields').replaceChildren(...fields.map((name, n) => {
      const label = document.createElement('label');
      const input = document.createElement('input');
      input.name = `method-${n}`;
      label.append(name, input);
      return label;
    }));
  });
}
