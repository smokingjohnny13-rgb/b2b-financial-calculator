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
  // Explain the gap against the usual order, even when both quantities are 1,000.
  const shortfall = () => ru ?
    'При заказе ' + format(units) + ' шт. прибыль снизится на ' + money(-delta) + '.' :
    'At ' + format(units) + ' units, gross profit falls by ' + money(-delta) + '.';
  set('rounding','');
  // Two outcomes only. Use exact integer comparisons before formatting.
  const baselineWithDiscount = 1000 * perUnit;
  const spread = profit - baselineWithDiscount;
  const needed = base - baselineWithDiscount;
  let hint;
  if (rate === 0) {
    hint = ru ? 'Без скидки привычный заказ сохраняет прибыль.' : 'At full price, the usual order preserves your profit.';
  } else if (profit < base) {
    hint = perUnit <= 0 ? shortfall() : '';
  } else if (profit === base) {
    hint = ru ? 'Чтобы сохранить прибыль, покупатель должен выкупить все ' + format(units) + ' шт.' :
      'The buyer must take all ' + format(units) + ' units to preserve your profit.';
  } else {
    const pct = 3 * needed === 2 * spread ? '66⅔%' :
      (10000 * needed % spread ? '≈ ' : '') +
      (100 * needed / spread).toLocaleString(ru ? 'ru-RU' : 'en-US', {maximumFractionDigits: 2}) + '%';
    hint = ru ? 'Если возможны только 1 000 или ' + format(units) + ' шт., порог окупаемости — ' + pct + ' вероятности большего заказа.' :
      'If the buyer takes either 1,000 or ' + format(units) + ' units, the break-even chance of the larger order is ' + pct + '.';
  }
  set('threshold',hint);
  if (perUnit <= 0) {
    set('answer',ru ? 'Объём не окупит скидку.' : 'More units won’t cover this discount.');
    set('reason',ru ? 'Цена не превышает себестоимость. Уменьшите скидку до уровня ниже 30%.' : 'You’re selling at or below cost. Try a discount under 30%.');
    return;
  }
  const minimum = Math.ceil(base / perUnit);
  const target = format(minimum);
  const missing = minimum - units;
  set('answer',ru ? 'Минимум для прежней прибыли — ' + target + ' шт. по ' + money(price) + '.' :
    'To keep your profit, sell at least ' + target + ' units at ' + money(price) + '.');
  if (missing > 0) {
    set('reason',shortfall() + (ru ? ' Нужно ещё ' + format(missing) + ' шт.' :
      ' Ask for ' + format(missing) + (missing === 1 ? ' more unit.' : ' more units.')));
  } else {
    set('reason',ru ? 'При таком объёме валовая прибыль не снизится.' : 'This order covers your original gross profit.');
  }
  if (base % perUnit !== 0) {
    const quotient = (base / perUnit).toLocaleString(ru ? 'ru-RU' : 'en-US', {maximumFractionDigits: 2});
    const sign = base * 100 % perUnit === 0 ? ' = ' : ' ≈ ';
    const calculation = money(base) + ' ÷ ' + money(perUnit) + sign + quotient;
    set('rounding',ru ?
      calculation + ' шт. Товар продаётся поштучно, поэтому округляем вверх до ' + target + ' шт.' :
      calculation + ' units. You can only sell whole units, so round up to ' + target + '.');
  }
}

const cutDays = byId('cutDays');
function showTerms() {
  const days = Number(cutDays.value);
  const format = new Intl.NumberFormat(ru ? 'ru-RU' : 'en-US', {
    style: 'currency', currency: ru ? 'RUB' : 'USD'
  });
  // Percent and cents cancel. Round the aggregate once to the nearest cent.
  // With a denominator of 365, the first remainder that rounds up is 183.
  const cost = d => format.format(Math.floor((27 * 100000 * 12 * d + 182) / 365) / 100);
  cutDays.style.setProperty('--fill', days / 30 * 100 + '%');
  byId('daysValue').textContent = days + (ru ? ' дн.' : days === 1 ? ' day' : ' days');
  byId('termCost').textContent = cost(30);
  byId('termGain').textContent = (days ? '+' : '') + cost(days);
}
cutDays.addEventListener('input',showTerms);

function switchLanguage(lang) {
  ru = lang === 'ru';
  document.documentElement.lang = lang;
  document.querySelectorAll('[data-screen]').forEach(img => {
    img.src = 'assets/' + img.dataset.screen + '-' + lang + '.webp';
    img.alt = ru ? img.dataset.altRu : img.dataset.altEn;
  });
  byId('guide').href = 'https://github.com/smokingjohnny13-rgb/b2b-financial-calculator/blob/main/' + (ru ? 'README_RU.md' : 'README.md');
  document.title = ru ? 'NotaBigDeal — калькулятор B2B-сделок для Android' : 'NotaBigDeal — B2B Deal & Margin Calculator for Android';
  phrases.forEach(([node,en]) => { node.textContent = ru ? node.dataset.ru : en; });
  languages.forEach(btn => btn.setAttribute('aria-pressed',String(btn.lang === lang)));
  document.querySelector('.small').setAttribute('aria-label',ru ? 'Скачать APK' : 'Download APK');
  calculate();
  showTerms();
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
  quantity.value = 1300;
  calculate();
});
const panels = document.querySelectorAll('.feature');
const screens = document.querySelectorAll('.screens .phone');
panels.forEach((panel,index) => panel.addEventListener('toggle',() => {
  if (!panel.open) return;
  panels.forEach(other => { if (other !== panel) other.open = false; });
  screens.forEach((phone,i) => { phone.hidden = i !== index; });
}));
