import React from 'react';
import { createRoot } from 'react-dom/client';
import { Button } from '@vaadin/react-components/Button.js';
import Keycloak from 'keycloak-js';
import './style.css';

const zone = 'Europe/Minsk';
const host = window.location.hostname;
const pagePort = window.location.port;
const keycloakPort = pagePort === '8082' ? '8080' : pagePort === '30080' ? '30081' : pagePort;
const keycloak = new Keycloak({
  url: import.meta.env.VITE_KEYCLOAK_URL || `${window.location.protocol}//${host}${keycloakPort ? `:${keycloakPort}` : ''}`,
  realm: 'clinic',
  clientId: 'clinic-frontend',
});
const forceLogin = new URLSearchParams(window.location.search).get('login') === '1';

const dateLabel = new Intl.DateTimeFormat('ru-RU', {
  timeZone: zone, day: 'numeric', month: 'long', year: 'numeric',
});
const dateTimeLabel = new Intl.DateTimeFormat('ru-RU', {
  timeZone: zone, day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit',
});

function localDate(value) {
  const date = new Date(value);
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit',
  }).formatToParts(date);
  const valueOf = type => parts.find(part => part.type === type).value;
  return `${valueOf('year')}-${valueOf('month')}-${valueOf('day')}`;
}

const calendarMonths = ['Январь', 'Февраль', 'Март', 'Апрель', 'Май', 'Июнь', 'Июль', 'Август', 'Сентябрь', 'Октябрь', 'Ноябрь', 'Декабрь'];
const calendarWeekdays = ['Пн', 'Вт', 'Ср', 'Чт', 'Пт', 'Сб', 'Вс'];

function DatePickerCalendar({ value, min, max, onChange }) {
  const [open, setOpen] = React.useState(false);
  const [visibleMonth, setVisibleMonth] = React.useState(value.slice(0, 7));
  const [year, month] = visibleMonth.split('-').map(Number);
  const monthStart = new Date(Date.UTC(year, month - 1, 1));
  const offset = (monthStart.getUTCDay() + 6) % 7;
  const daysInMonth = new Date(Date.UTC(year, month, 0)).getUTCDate();
  const cells = Array.from({ length: Math.ceil((offset + daysInMonth) / 7) * 7 }, (_, index) => {
    const day = index - offset + 1;
    if (day < 1 || day > daysInMonth) return null;
    return `${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
  });
  const minMonth = min.slice(0, 7);
  const maxMonth = max.slice(0, 7);
  const previousMonth = new Date(Date.UTC(year, month - 2, 1)).toISOString().slice(0, 7);
  const nextMonth = new Date(Date.UTC(year, month, 1)).toISOString().slice(0, 7);
  const prettyDate = value
    ? new Intl.DateTimeFormat('ru-RU', { timeZone: 'UTC', day: 'numeric', month: 'long', year: 'numeric' }).format(new Date(`${value}T12:00:00Z`))
    : 'Выберите дату';

  function choose(date) {
    onChange(date);
    setOpen(false);
  }

  return <div className="appointment-date-picker">
    <span className="date-picker-label">Дата приёма</span>
    <button className="date-picker-trigger" type="button" aria-haspopup="dialog" aria-expanded={open} onClick={() => setOpen(value => !value)}>
      <span>{prettyDate}</span><svg className="date-picker-trigger-icon" aria-hidden="true" viewBox="0 0 24 24"><rect x="3.5" y="5" width="17" height="15.5" rx="3"/><path d="M7.5 3.5v3M16.5 3.5v3M4 9.5h16"/></svg>
    </button>
    {open && <div className="calendar-popover" role="dialog" aria-label="Выбор даты приёма">
      <div className="calendar-header">
        <button type="button" aria-label="Предыдущий месяц" disabled={previousMonth < minMonth} onClick={() => setVisibleMonth(previousMonth)}>‹</button>
        <strong>{calendarMonths[month - 1]} {year}</strong>
        <button type="button" aria-label="Следующий месяц" disabled={nextMonth > maxMonth} onClick={() => setVisibleMonth(nextMonth)}>›</button>
      </div>
      <div className="calendar-weekdays">{calendarWeekdays.map(day => <span key={day}>{day}</span>)}</div>
      <div className="calendar-days">{cells.map((date, index) => date
        ? <button key={date} type="button" className={date === value ? 'selected' : ''} disabled={date < min || date > max} onClick={() => choose(date)}>{Number(date.slice(-2))}</button>
        : <span key={`empty-${index}`} aria-hidden="true" />)}</div>
      <div className="calendar-footer">
        <button type="button" disabled={localDate(Date.now()) < min || localDate(Date.now()) > max} onClick={() => choose(localDate(Date.now()))}>Сегодня</button>
        <button type="button" onClick={() => setOpen(false)}>Закрыть</button>
      </div>
    </div>}
  </div>;
}

function App() {
  const [user, setUser] = React.useState(null);
  const [isRegistrar, setIsRegistrar] = React.useState(false);
  const [requests, setRequests] = React.useState([]);
  const [doctors, setDoctors] = React.useState([]);
  const [selectedDoctor, setSelectedDoctor] = React.useState('');
  const [selectedDate, setSelectedDate] = React.useState(localDate(Date.now() + 86400000));
  const [slots, setSlots] = React.useState([]);
  const [selectedSlot, setSelectedSlot] = React.useState('');
  const [appointments, setAppointments] = React.useState([]);
  const [busy, setBusy] = React.useState(false);
  const [loading, setLoading] = React.useState(true);
  const [notice, setNotice] = React.useState('');
  const [noticeKind, setNoticeKind] = React.useState('');

  const authFetch = React.useCallback(async (url, options = {}) => {
    await keycloak.updateToken(30);
    const response = await fetch(url, {
      ...options,
      headers: { Accept: 'application/json', ...(options.body ? { 'Content-Type': 'application/json' } : {}),
        Authorization: `Bearer ${keycloak.token}`, ...options.headers },
    });
    if (!response.ok) {
      let message = 'Не удалось выполнить действие. Попробуйте ещё раз.';
      try {
        const body = await response.json();
        message = body.detail || body.error || message;
      } catch { /* Ответ может быть пустым. */ }
      throw new Error(message);
    }
    return response.status === 204 ? null : response.json();
  }, []);

  const showNotice = (message, kind = 'success') => {
    setNotice(message);
    setNoticeKind(kind);
    window.setTimeout(() => setNotice(''), 5000);
  };

  const refreshRequests = React.useCallback(async () => {
    if (!keycloak.authenticated || !isRegistrar) return;
    try { setRequests(await authFetch('/api/v1/tickets/registrar/requests')); }
    catch (error) { showNotice(error.message, 'error'); }
  }, [authFetch, isRegistrar]);

  const refreshAppointments = React.useCallback(async () => {
    if (!keycloak.authenticated) return;
    try { setAppointments(await authFetch('/api/v1/tickets/mine')); }
    catch (error) { showNotice(error.message, 'error'); }
  }, [authFetch]);

  React.useEffect(() => {
    let active = true;
    Promise.all([
      keycloak.init({ onLoad: forceLogin ? 'login-required' : 'check-sso', checkLoginIframe: false, pkceMethod: 'S256' }),
      fetch('/api/v1/public/doctors').then(response => {
        if (!response.ok) throw new Error('Не удалось загрузить список врачей');
        return response.json();
      }),
    ]).then(([authenticated, catalog]) => {
      if (!active) return;
      setDoctors(catalog);
      const requestedDoctor = new URLSearchParams(window.location.search).get('doctorId');
      const doctor = catalog.find(item => String(item.id) === requestedDoctor) || catalog[0];
      if (doctor) setSelectedDoctor(String(doctor.id));
      if (authenticated) {
        setUser(keycloak.tokenParsed?.name || keycloak.tokenParsed?.preferred_username || 'Пациент');
        setIsRegistrar(keycloak.tokenParsed?.realm_access?.roles?.includes('REGISTRAR') || false);
      }
    }).catch(error => showNotice(error.message || 'Не удалось подключиться к сервису входа', 'error'))
      .finally(() => active && setLoading(false));
    return () => { active = false; };
  }, []);

  React.useEffect(() => {
    if (!selectedDoctor || !selectedDate) { setSlots([]); return; }
    let active = true;
    setSelectedSlot('');
    fetch(`/api/v1/public/doctors/${encodeURIComponent(selectedDoctor)}/slots?date=${encodeURIComponent(selectedDate)}`)
      .then(response => response.ok ? response.json() : Promise.reject(new Error('Не удалось загрузить свободное время')))
      .then(value => active && setSlots(value))
      .catch(error => active && showNotice(error.message, 'error'));
    return () => { active = false; };
  }, [selectedDoctor, selectedDate]);

  React.useEffect(() => { if (user) refreshAppointments(); }, [user, refreshAppointments]);
  React.useEffect(() => { if (isRegistrar) refreshRequests(); }, [isRegistrar, refreshRequests]);

  async function signIn() {
    await keycloak.login({ redirectUri: window.location.href });
  }

  async function requestAppointment() {
    if (!selectedDoctor || !selectedSlot) return;
    setBusy(true);
    try {
      await authFetch('/api/v1/tickets', {
        method: 'POST', body: JSON.stringify({ doctorId: selectedDoctor, appointmentAt: selectedSlot }),
      });
      showNotice('Заявка отправлена. Регистратор свяжется с вами для подтверждения времени.');
      setSelectedSlot('');
      await refreshAppointments();
      await refreshRequests();
    } catch (error) { showNotice(error.message, 'error'); }
    finally { setBusy(false); }
  }

  async function confirmRequest(request) {
    setBusy(true);
    try {
      await authFetch(`/api/v1/tickets/registrar/${request.id}/confirm`, {
        method: 'POST', body: JSON.stringify({ appointmentAt: request.appointmentAt }),
      });
      showNotice('Приём подтверждён.');
      await Promise.all([refreshRequests(), refreshAppointments()]);
    } catch (error) { showNotice(error.message, 'error'); }
    finally { setBusy(false); }
  }

  async function cancel(appointment) {
    if (!window.confirm(`Отменить запись на ${dateTimeLabel.format(new Date(appointment.appointmentAt))}?`)) return;
    setBusy(true);
    try {
      await authFetch(`/api/v1/tickets/${appointment.id}`, { method: 'DELETE' });
      showNotice('Запись отменена.');
      await refreshAppointments();
      if (selectedDoctor === appointment.doctorId) {
        const nextSlots = await fetch(`/api/v1/public/doctors/${encodeURIComponent(selectedDoctor)}/slots?date=${encodeURIComponent(localDate(appointment.appointmentAt))}`).then(response => response.json());
        setSlots(nextSlots);
      }
    } catch (error) { showNotice(error.message, 'error'); }
    finally { setBusy(false); }
  }

  const doctorName = id => doctors.find(doctor => String(doctor.id) === String(id))?.displayName || 'Врач';
  const earliest = localDate(Date.now());
  const latest = localDate(Date.now() + 30 * 86400000);

  return <div className="page-shell">
    <header className="topbar">
      <a className="brand" href="/"><span className="brand-mark" aria-hidden="true"></span><span>Медицинский центр<small>ЗАБОТА И ЭКСПЕРТИЗА</small></span></a>
      <nav aria-label="Навигация по кабинету"><a href="/#services">Услуги</a><a href="/#team">Специалисты</a><a className="nav-current" href="#booking">Запись</a><a href="#my-visits">Мои визиты</a></nav>
      <div className="topbar-actions">{user ? <div className="user-chip"><span className="user-dot"></span><span className="user-name">{user}</span><Button theme="tertiary" onClick={() => keycloak.logout({ redirectUri: window.location.origin })}>Выйти</Button></div>
        : <Button theme="primary pill" onClick={signIn}>Войти</Button>}</div>
    </header>

    <main>
      <section className="hero">
        <div><span className="eyebrow"><span className="pulse"></span> ЗАБОТА О ЗДОРОВЬЕ — БЕЗ ЛИШНИХ ШАГОВ</span>
          <h1>Пора выбрать<br /><em>удобное время.</em></h1>
          <p>Выберите специалиста, найдите свободный час и сохраните запись в личном кабинете.</p>
          <a className="hero-link" href="#booking">Перейти к записи</a>
        </div>
        <div className="hero-art" aria-hidden="true"><div className="orb orb-one"></div><div className="orb orb-two"></div><span className="art-plus"></span><div className="art-caption">ВАШЕ<br />ЗДОРОВЬЕ<br /><b>В ФОКУСЕ</b></div></div>
      </section>

      {notice && <div className={`notice ${noticeKind}`} role="status">{notice}<button onClick={() => setNotice('')} aria-label="Закрыть">×</button></div>}

      <section className="booking-section" id="booking">
        <div className="section-title"><div><span className="eyebrow">ОНЛАЙН-ЗАПИСЬ</span><h2>Запланируйте визит</h2></div><span className="step-count">01 <i>/</i> 03</span></div>
        <div className="booking-layout">
          <div className="booking-card">
            <div className="step-heading"><span>1</span><div><h3>Выберите специалиста</h3><p>Запись доступна к врачам с опубликованным профилем</p></div></div>
            {loading ? <div className="skeleton"></div> : doctors.length ? <select aria-label="Специалист" value={selectedDoctor} onChange={event => setSelectedDoctor(event.target.value)}>
              {doctors.map(doctor => <option key={doctor.id} value={doctor.id}>{doctor.displayName} · {doctor.specialization}</option>)}
            </select> : <p className="empty">Сейчас нет специалистов с доступной записью.</p>}

            <div className="step-heading second"><span>2</span><div><h3>Укажите день</h3><p>Приём ведётся по будням, с 9:00 до 17:00</p></div></div>
            <DatePickerCalendar value={selectedDate} min={earliest} max={latest} onChange={setSelectedDate} />

            <div className="step-heading second"><span>3</span><div><h3>Подберите время</h3><p>{selectedDate ? `Свободные часы на ${dateLabel.format(new Date(`${selectedDate}T12:00:00`))}` : 'Сначала выберите дату'}</p></div></div>
            {slots.length ? <div className="slot-grid">{slots.map(slot => <Button key={slot} theme={selectedSlot === slot ? 'primary pill' : 'tertiary pill'} onClick={() => setSelectedSlot(slot)}>{new Intl.DateTimeFormat('ru-RU', { timeZone: zone, hour: '2-digit', minute: '2-digit' }).format(new Date(slot))}</Button>)}</div>
              : <div className="empty-slot">{selectedDate ? 'На этот день свободного времени нет. Выберите другую дату.' : 'Выберите дату, чтобы увидеть свободное время.'}</div>}
            <div className="booking-footer"><span>Время указано по Минску</span><Button theme="primary pill large" disabled={!selectedSlot || busy} onClick={user ? requestAppointment : signIn}>{!user ? 'Войдите для записи' : busy ? 'Сохраняем…' : 'Записаться'}</Button></div>
            {!user && <div className="login-hint">Чтобы сохранить запись, войдите через учётную запись пациента.</div>}
          </div>
          <aside className="booking-aside"><span className="aside-icon" aria-hidden="true"><span className="icon-cross"></span></span><h3>Всё под контролем</h3><p>Запись появится в личном кабинете. При необходимости её можно отменить до начала приёма.</p><div className="aside-line"></div><p className="aside-small">Новые даты открываются на ближайшие 30 дней.</p></aside>
        </div>
      </section>

      {isRegistrar && <section className="visits-section registrar-section" id="registrar-requests">
        <div className="section-title"><div><span className="eyebrow">РАБОЧЕЕ МЕСТО</span><h2>Заявки на запись</h2></div><Button theme="tertiary pill" disabled={busy} onClick={refreshRequests}>Обновить</Button></div>
        {requests.length ? <div className="visit-list">{requests.map(request => <article className="visit-card" key={request.id}>
          <div className="visit-info"><h3>{doctorName(request.doctorId)}</h3><p>Пациент: {request.patientSubject} · желаемое время: {dateTimeLabel.format(new Date(request.appointmentAt))}</p></div>
          <Button theme="primary pill" disabled={busy} onClick={() => confirmRequest(request)}>Подтвердить время</Button>
        </article>)}</div> : <div className="no-visits"><div><h3>Новых заявок нет</h3></div></div>}
      </section>}

      <section className="visits-section" id="my-visits">
        <div className="section-title"><div><span className="eyebrow">ЛИЧНЫЙ КАБИНЕТ</span><h2>Мои записи</h2></div>{user && <span className="count">{appointments.length} {appointments.length === 1 ? 'визит' : 'визитов'}</span>}</div>
        {!user ? <div className="signin-panel"><div className="signin-icon" aria-hidden="true"><span className="icon-cross"></span></div><div><h3>Войдите, чтобы увидеть свои визиты</h3><p>Личные записи доступны только владельцу учётной записи.</p></div><Button theme="primary pill" onClick={signIn}>Войти</Button></div>
          : appointments.length ? <div className="visit-list">{appointments.map(appointment => {
            const future = new Date(appointment.appointmentAt).getTime() > Date.now();
            const booked = appointment.status === 'BOOKED';
            const requested = appointment.status === 'REQUESTED';
            return <article className={`visit-card ${appointment.status === 'CANCELLED' ? 'visit-cancelled' : ''}`} key={appointment.id}>
              <div className="visit-date"><span>{new Intl.DateTimeFormat('ru-RU', { timeZone: zone, day: '2-digit' }).format(new Date(appointment.appointmentAt))}</span><small>{new Intl.DateTimeFormat('ru-RU', { timeZone: zone, month: 'short' }).format(new Date(appointment.appointmentAt)).replace('.', '')}</small></div>
              <div className="visit-info"><h3>{doctorName(appointment.doctorId)}</h3><p>{dateTimeLabel.format(new Date(appointment.appointmentAt))} \u00b7 {booked ? '\u041f\u0440\u0438\u0451\u043c \u043f\u043e\u0434\u0442\u0432\u0435\u0440\u0436\u0434\u0451\u043d' : requested ? '\u041e\u0436\u0438\u0434\u0430\u0435\u0442 \u043f\u043e\u0434\u0442\u0432\u0435\u0440\u0436\u0434\u0435\u043d\u0438\u044f \u0440\u0435\u0433\u0438\u0441\u0442\u0440\u0430\u0442\u043e\u0440\u043e\u043c' : '\u0417\u0430\u044f\u0432\u043a\u0430 \u043e\u0442\u043c\u0435\u043d\u0435\u043d\u0430'}</p></div>
              {booked && <span className="visit-status">Подтверждён</span>}
              {requested && <span className="visit-status visit-pending">Ожидает подтверждения</span>}
              {booked && future && <Button theme="tertiary error pill" disabled={busy} onClick={() => cancel(appointment)}>Отменить</Button>}
              {requested && <Button theme="tertiary error pill" disabled={busy} onClick={() => cancel(appointment)}>Отозвать заявку</Button>}
            </article>;
          })}</div> : <div className="no-visits"><span className="icon-cross" aria-hidden="true"></span><div><h3>Пока нет запланированных визитов</h3><p>Выберите специалиста и подходящее время — запись появится здесь.</p></div></div>}
      </section>
    </main>
    <footer><a className="brand" href="/"><span className="brand-mark" aria-hidden="true"></span><span>Медицинский центр<small>ЗАБОТА И ЭКСПЕРТИЗА</small></span></a><span>Ваше здоровье — наша забота</span><a href="/#team">Специалисты</a></footer>
  </div>;
}

createRoot(document.getElementById('root')).render(<App />);
