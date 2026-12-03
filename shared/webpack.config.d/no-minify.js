// Без стискання terser: запасна JavaScript-версія (старі iPhone) інакше збирається понад 15 хв і з'їдає 3+ ГБ пам'яті.
// Kotlin уже прибирає невикористаний код сам; Cloudflare віддає файли стиснутими (gzip/brotli).
config.optimization = config.optimization || {};
config.optimization.minimize = false;
