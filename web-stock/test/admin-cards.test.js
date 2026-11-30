// Картки товару й магазину у вебадмінці.
import assert from 'node:assert/strict';
import test from 'node:test';
import { proxyBase, siteProduct, siteSearchBody, stockByShop } from '../src/admin.js';

test('посередник: Cloudflare Pages — свій домен, GitHub Pages — воркер', () => {
  assert.equal(proxyBase('chudoskan.pages.dev', 'https://chudoskan.pages.dev'), 'https://chudoskan.pages.dev/proxy');
  assert.equal(proxyBase('nikifor3663636.github.io', 'https://nikifor3663636.github.io'), 'https://chudoskan-proxy.chudoskan.workers.dev');
});

test('пошук на сайті — змінні без ручного екранування', () => {
  const body = JSON.parse(siteSearchBody('Лялька "Барбі"', 3));
  assert.deepEqual(body.variables, { q: 'Лялька "Барбі"', n: 3 });
  assert.match(body.query, /products\(search:\$q,pageSize:\$n\)/);
  assert.match(body.query, /external_id/);
});

const item = (extra = {}) => ({
  external_id: 'A-1', name: 'Лялька', url_key: 'lyalka', url_suffix: '.html', stock_status: 'IN_STOCK',
  price_range: { minimum_price: { regular_price: { value: 500 }, final_price: { value: 399 }, discount: { percent_off: 20.2 } } },
  small_image: { url: 'https://chudo-ostriv.com.ua/media/catalog/product/l.jpg' }, ...extra,
});

test('товар сайту: точний артикул, ціна зі знижкою, фото без заглушки', () => {
  const found = siteProduct({ data: { products: { items: [item({ external_id: 'B' }), item()] } } }, { article: 'A-1' });
  assert.deepEqual(found, {
    name: 'Лялька', url: 'https://chudo-ostriv.com.ua/ua/lyalka.html', image: 'https://chudo-ostriv.com.ua/media/catalog/product/l.jpg',
    price: 399, oldPrice: 500, discount: 20, inStock: true,
  });
  const plain = siteProduct({ data: { products: { items: [item({ small_image: { url: 'x/placeholder/y.jpg' },
    price_range: { minimum_price: { regular_price: { value: 100 }, final_price: { value: 100 } } }, stock_status: 'OUT_OF_STOCK' })] } } }, { article: 'A-1' });
  assert.equal(plain.image, null);
  assert.equal(plain.oldPrice, null);
  assert.equal(plain.discount, null);
  assert.equal(plain.inStock, false);
});

test('без точного артикулу: за штрихкодом — лише єдиний результат', () => {
  const one = { data: { products: { items: [item({ external_id: 'Z' })] } } };
  assert.equal(siteProduct(one, { article: 'A-1' }), null);
  assert.equal(siteProduct(one, { byBarcode: true })?.name, 'Лялька');
  assert.equal(siteProduct({ data: { products: { items: [item(), item()] } } }, { byBarcode: true }), null);
  assert.equal(siteProduct({ errors: [{ message: 'x' }] }), null);
});

test('залишки по магазинах: назва магазину з адреси, від більшого, нулі окремо', () => {
  const result = stockByShop({ 22: 5, 7: 12, 9: 0, 99: 1 },
    [{ code: '22', shop_id: 's22', city: 'Одеса' }, { code: '7', name: 'ЧО 7 Київ', city: 'Київ' }, { code: '9', shop_id: 's9' }],
    [{ id: 's22', address: 'ЧО 22 Одеса · ТРЦ Gagarin Plaza' }]);
  assert.deepEqual(result.rows.map(row => [row.code, row.name, row.mall, row.qty]), [
    ['7', 'ЧО 7 Київ', '', 12], ['22', 'ЧО 22 Одеса', 'ТРЦ Gagarin Plaza', 5], ['99', 'Склад 99', '', 1],
  ]);
  assert.equal(result.total, 18);
  assert.equal(result.empty, 1);
});
