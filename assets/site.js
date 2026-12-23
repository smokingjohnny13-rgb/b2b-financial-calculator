const byId = id => document.getElementById(id);
const languages = document.querySelectorAll('.langs button');
const phrases = [...document.querySelectorAll('[data-ru]')].map(node => [node,node.textContent]);
const discount = byId('discount');
const quantity = byId('quantity');
let ru = false;

// Same unit economics as Promo Lift. Whole amounts keep the break-even boundary exact.
function calculate() {
  for (const slider of [discount,quantity]) {
    const progress = (slider.value - slider.min) / (slider.max - slider.min);
    slider.style.setProperty('--fill',progress * 100 + '%');
  }
  const rate = Number(discount.value);
  const units = Number(quantity.value);
  const price = 100 - rate;
  const perUnit = price - 70;
  const base = 1000 * (100 - 70);
  const profit = units * perUnit;
  const delta = profit - base;
  const format = n => n.toLocaleString(ru ? 'ru-RU' : 'en-US');
  const money = n => ru ? format(n) + ' ₽' : (n < 0 ? '−' : '') + '$' + format(Math.abs(n));
  const set = (id, value) => { byId(id).textContent = value; };
  set('discountValue',rate + '%');
  set('quantityValue',format(units));
  set('usual',money(base));
  set('profit',money(profit));
  set('delta',delta === 0 ? (ru ? 'Прибыль та же' : 'Same profit') : (delta > 0 ? '+' : '') + money(delta));
  byId('delta').classList.toggle('gain',delta >= 0);
  if (perUnit <= 0) {
    set('answer',ru ? 'Объём не окупит скидку.' : 'More units won’t cover this discount.');
    set('reason',ru ? 'Цена не превышает себестоимость. Уменьшите скидку до уровня ниже 30%.' : 'You’re selling at or below cost. Try a discount under 30%.');
    return;
  }
  const minimum = Math.ceil(base / perUnit);
  const target = format(minimum);
  const difference = format(Math.abs(units - minimum));
  set('answer',ru ? 'Минимум для прежней прибыли — ' + target + ' шт. по ' + money(price) + '.' :
    'To keep your profit, sell at least ' + target + ' units at ' + money(price) + '.');
  set('reason',units < minimum ?
    (ru ? 'Попросите увеличить заказ ещё на ' + difference + ' шт.' : 'Ask for another ' + difference + (minimum-units === 1 ? ' unit.' : ' units.')) :
    (ru ? 'При таком объёме валовая прибыль не снизится.' : 'This order covers your original gross profit.'));
}

function switchLanguage(lang) {
  ru = lang === 'ru';
  document.documentElement.lang = lang;
  document.title = ru ? 'NotaBigDeal — калькулятор B2B-сделок для Android' : 'NotaBigDeal — B2B Deal & Margin Calculator for Android';
  phrases.forEach(([node,en]) => { node.textContent = ru ? node.dataset.ru : en; });
  languages.forEach(btn => btn.setAttribute('aria-pressed',String(btn.lang === lang)));
  document.querySelector('.small').setAttribute('aria-label',ru ? 'Скачать APK' : 'Download APK');
  calculate();
}
languages.forEach(btn => btn.addEventListener('click',() => {
  switchLanguage(btn.lang);
  try { localStorage.setItem('nbd-lang',btn.lang); } catch {}
}));
let locale = /^(ru|be)\b/i.test(navigator.language) ? 'ru' : 'en';
try {
  const saved = localStorage.getItem('nbd-lang');
  if (['ru','en'].includes(saved)) locale = saved;
} catch {}
switchLanguage(locale);
[discount,quantity].forEach(input => input.addEventListener('input',calculate));
byId('reset').addEventListener('click',() => {
  discount.value = 5;
  quantity.value = 1100;
  calculate();
});
const panels = document.querySelectorAll('.feature');
const screens = document.querySelectorAll('.screens .phone');
panels.forEach((panel,index) => panel.addEventListener('toggle',() => {
  if (!panel.open) return;
  panels.forEach(other => { if (other !== panel) other.open = false; });
  screens.forEach((phone,i) => { phone.hidden = i !== index; });
}));
