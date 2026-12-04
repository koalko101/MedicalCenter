const grid = document.querySelector('#doctor-grid');
const status = document.querySelector('#catalog-status');
const count = document.querySelector('#doctor-count');

function node(tag, className, value) {
  const element = document.createElement(tag);
  if (className) element.className = className;
  if (value !== undefined) element.textContent = value;
  return element;
}

function safeHttps(raw) {
  try {
    const url = new URL(raw);
    return url.protocol === 'https:' ? url.href : null;
  } catch { return null; }
}

function portrait(doctor, className = 'doctor-photo') {
  const src = safeHttps(doctor.photoUrl);
  if (!src) return node('div', 'photo-placeholder', doctor.displayName.split(/\s+/).slice(0, 2).map(part => part[0]).join(''));
  const image = node('img', className);
  image.src = src;
  image.alt = `Фотография: ${doctor.displayName}`;
  image.loading = 'lazy';
  image.referrerPolicy = 'no-referrer';
  image.onerror = () => image.replaceWith(node('div', 'photo-placeholder', doctor.displayName.split(/\s+/).slice(0, 2).map(part => part[0]).join('')));
  return image;
}

function createCard(doctor) {
  const article = node('article', 'doctor-card');
  article.append(portrait(doctor));
  const content = node('div', 'card-content');
  content.append(node('span', 'specialty', doctor.specialization));
  content.append(node('h3', '', doctor.displayName));
  content.append(node('p', '', doctor.biography));
  const meta = node('div', 'card-meta');
  meta.append(node('span', '', `${doctor.experienceYears} лет практики`));
  const link = node('a', 'card-link', 'Профиль');
  link.href = `/doctors/${encodeURIComponent(doctor.id)}`;
  link.setAttribute('aria-label', `Профиль врача ${doctor.displayName}`);
  link.append(document.createTextNode(' '));
  link.append(node('span', '', '↗'));
  meta.append(link);
  const appointmentLink = node('a', 'card-link', 'Записаться');
  appointmentLink.href = `/appointments?doctorId=${encodeURIComponent(doctor.id)}`;
  meta.append(appointmentLink);
  content.append(meta);
  article.append(content);
  return article;
}

function renderProfile(doctor) {
  document.title = `${doctor.displayName} — специалист медицинского центра`;
  document.querySelector('main').replaceChildren();
  const main = document.querySelector('main');
  const shell = node('section', 'profile-shell');
  const back = node('a', 'back-link', '← Все специалисты');
  back.href = '/#team';
  shell.append(back);
  const head = node('div', 'profile-head');
  head.append(portrait(doctor));
  const copy = node('div');
  copy.append(node('span', 'specialty', doctor.specialization));
  copy.append(node('h1', '', doctor.displayName));
  copy.append(node('span', 'count', `${doctor.experienceYears} лет практики`));
  copy.append(node('p', 'profile-bio', doctor.biography));
  const info = node('div', 'profile-info');
  if (doctor.publicPhone) { const phone = node('a', '', doctor.publicPhone); phone.href = `tel:${doctor.publicPhone}`; info.append(phone); }
  if (doctor.publicEmail) { const email = node('a', '', doctor.publicEmail); email.href = `mailto:${doctor.publicEmail}`; info.append(email); }
  if (doctor.officeAddress) info.append(node('span', '', doctor.officeAddress));
  const appointmentLink = node('a', '', 'Записаться на приём ↗');
  appointmentLink.href = `/appointments?doctorId=${encodeURIComponent(doctor.id)}`;
  info.append(appointmentLink);
  copy.append(info);
  head.append(copy);
  shell.append(head);

  const serviceBlock = node('section', 'profile-block');
  serviceBlock.id = 'profile-services';
  serviceBlock.append(node('h2', '', 'Услуги и направления'));
  const serviceList = node('div', 'service-list');
  (doctor.services || []).forEach(service => {
    const item = node('article', 'service-item');
    item.append(node('h3', '', service.name), node('p', '', service.description), node('p', '', service.price));
    serviceList.append(item);
  });
  if (!doctor.services?.length) serviceList.append(node('p', 'status', 'Информация об услугах скоро появится.'));
  serviceBlock.append(serviceList);
  shell.append(serviceBlock);

  const credentialsBlock = node('section', 'profile-block');
  credentialsBlock.append(node('h2', '', 'Образование и документы'));
  const credentialList = node('div', 'credential-list');
  (doctor.credentials || []).forEach(item => {
    const card = node('article', 'credential-item');
    card.append(node('h3', '', item.title), node('p', '', `${item.institution} · ${item.issueYear}`));
    const url = safeHttps(item.documentUrl);
    if (url) {
      const link = node('a', '', 'Посмотреть документ ↗');
      link.href = url;
      link.target = '_blank';
      link.rel = 'noopener noreferrer';
      card.append(link);
    }
    credentialList.append(card);
  });
  if (!doctor.credentials?.length) credentialList.append(node('p', 'status', 'Документы не опубликованы.'));
  credentialsBlock.append(credentialList);
  shell.append(credentialsBlock);
  main.append(shell);
}

fetch('/api/v1/public/doctors', { headers: { Accept: 'application/json' } })
  .then(response => { if (!response.ok) throw new Error('Каталог временно недоступен'); return response.json(); })
  .then(doctors => {
    const selectedId = window.location.pathname.match(/^\/doctors\/(\d+)\/?$/)?.[1];
    if (selectedId) {
      const doctor = doctors.find(item => String(item.id) === selectedId);
      if (doctor) { renderProfile(doctor); return; }
      status.textContent = 'Профиль не найден или ещё не опубликован.';
      return;
    }
    count.textContent = `${doctors.length} ${doctors.length === 1 ? 'специалист' : 'специалистов'}`;
    if (!doctors.length) { status.textContent = 'Скоро здесь появится информация о наших специалистах.'; return; }
    status.hidden = true;
    doctors.forEach(doctor => grid.append(createCard(doctor)));
  })
  .catch(() => { status.textContent = 'Каталог временно недоступен. Попробуйте обновить страницу позже.'; });
