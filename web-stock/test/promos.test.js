// Акції мережі: ті самі правила, що в застосунку (shared/.../data/Promo.kt).
import assert from 'node:assert/strict';
import test from 'node:test';
import {
  filterPromos, parsePromoRows, parsePromoSheet, promoActive, promoAppliesTo, promoCounts, promoOnlineOnly, promoStores, readCsv,
} from '../src/promos.js';

test('магазини з «Канали і магазини» — як promoStores у застосунку', () => {
  assert.deepEqual(promoStores('Офлайн та онлайн; лише магазини ЧО 13, 14, 16, 034'), ['13', '14', '16', '34']);
  assert.deepEqual(promoStores('Офлайн; 10 магазинів ЧО (у пропозиції від 18.11: ЧО 17, 74, 76)'), ['17', '74', '76']);
  assert.deepEqual(promoStores('ЧО 17, ЧО 74 і чо 5'), ['17', '74', '5']);
  assert.equal(promoStores('Офлайн та онлайн'), null);
  assert.equal(promoStores('усі магазини Чудо Острів'), null);
  assert.equal(promoOnlineOnly('Онлайн'), true);
  assert.equal(promoOnlineOnly('Офлайн та онлайн'), false);
  assert.equal(promoOnlineOnly('Онлайн; лише магазини ЧО 5'), false);
});

const csv = [
  'Тема акції,ТМ,Постачальник,Початок,Кінець,Статус,Умови,Канали і магазини',
  'Акція А,Lego,Постачальник 1,01.11.2026,31.12.2026,Діє,"Знижка, 20%",Офлайн та онлайн',
  'Акція Б,Barbie,,03.11.2026,,Діє,,"Офлайн та онлайн; лише магазини ЧО 13, 14"',
  'Акція В,,,01.12.2026,31.12.2026,Заплановано,,Онлайн',
  'Акція Г,,,01.10.2026,20.11.2026,Завершено,,усі магазини Чудо Острів',
  ',,,,,,,',
].join('\r\n');

test('таблиця CSV → кампанії з охопленням', () => {
  const list = parsePromoSheet('\uFEFF' + csv);
  assert.deepEqual(list.map(c => [c.title, c.scope, c.stores]), [
    ['Акція А', 'network', null], ['Акція Б', 'stores', ['13', '14']], ['Акція В', 'online', null], ['Акція Г', 'network', null],
  ]);
  assert.deepEqual(list[0].details, [['Умови', 'Знижка, 20%'], ['Канали і магазини', 'Офлайн та онлайн']]);
  assert.throws(() => parsePromoSheet('Назва,Штрихкод\nx,1'), /Це не таблиця акцій/);
  assert.deepEqual(readCsv('a,"b ""c"""\n'), [['a', 'b "c"']]);
});

test('аркуш xlsx: заголовок не в першому рядку, дати — серійні числа Excel', () => {
  const [campaign] = parsePromoRows([['Акції ЧО'], [], ['Тема акції', 'Початок', 'Кінець', 'Статус'], ['Х', '46310', '46356.0', 'Діє']]);
  assert.equal(campaign.startsOn, '15.10.2026');
  assert.equal(campaign.endsOn, '30.11.2026');
});

test('що бачить магазин і що діє сьогодні', () => {
  const list = parsePromoSheet(csv);
  const today = 20261130;
  assert.deepEqual(list.map(c => promoActive(c, today)), [true, true, false, false]);
  assert.deepEqual(list.map(c => promoAppliesTo(c, '013')), [true, true, false, true]);
  assert.deepEqual(list.map(c => promoAppliesTo(c, '22')), [true, false, false, true]);
  assert.deepEqual(list.map(c => promoAppliesTo(c, null)), [true, false, false, true]);
  assert.deepEqual(promoCounts(list, today), { all: 4, active: 2, network: 1, stores: 1, online: 0 });
  assert.deepEqual(filterPromos(list, { code: '22' }, today).map(c => [c.title, c.state]), [['Акція А', 'active'], ['Акція Г', 'ended']]);
  assert.deepEqual(filterPromos(list, { scope: 'stores' }, today).map(c => c.title), ['Акція Б']);
  assert.deepEqual(filterPromos(list, { when: 'planned' }, today).map(c => c.title), ['Акція В']);
  assert.deepEqual(filterPromos(list, { query: 'barb' }, today).map(c => c.title), ['Акція Б']);
});
