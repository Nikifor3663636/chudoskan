<p align="center">
  <img src="docs/logo.png" alt="Чудо Острів" width="340">
</p>

<h1 align="center">ЧудоСкан</h1>

<p align="center">
  <b>Помічник продавця «Чудо Острів» у кишені.</b><br>
  Навів камеру на коробку — і за секунду видно ціну, скільки товару у твоєму магазині
  й у магазинах міста. Цінник — однією кнопкою.
</p>

<p align="center">
  <a href="https://github.com/Nikifor3663636/chudoskan/actions/workflows/android.yml"><img src="https://github.com/Nikifor3663636/chudoskan/actions/workflows/android.yml/badge.svg" alt="Android"></a>
  <a href="https://github.com/Nikifor3663636/chudoskan/actions/workflows/printer.yml"><img src="https://github.com/Nikifor3663636/chudoskan/actions/workflows/printer.yml/badge.svg" alt="ЧудоСкан Друк"></a>
  <a href="https://github.com/Nikifor3663636/chudoskan/actions/workflows/supabase.yml"><img src="https://github.com/Nikifor3663636/chudoskan/actions/workflows/supabase.yml/badge.svg" alt="Supabase"></a>
  <a href="https://github.com/Nikifor3663636/chudoskan/releases/latest"><img src="https://img.shields.io/github/v/release/Nikifor3663636/chudoskan?label=%D0%B2%D0%B5%D1%80%D1%81%D1%96%D1%8F&color=FF7500" alt="Версія"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Windows-10%20%7C%2011-0078D4?logo=windows&logoColor=white" alt="Windows 10, 11">
</p>

<p align="center">
  <a href="https://nikifor3663636.github.io/chudoskan/"><img src="https://img.shields.io/badge/%E2%AC%87%20%D0%92%D1%81%D1%82%D0%B0%D0%BD%D0%BE%D0%B2%D0%B8%D1%82%D0%B8-FF7500?style=for-the-badge" alt="Встановити"></a>
  &nbsp;
  <a href="ARCHITECTURE.md"><img src="https://img.shields.io/badge/%D0%90%D1%80%D1%85%D1%96%D1%82%D0%B5%D0%BA%D1%82%D1%83%D1%80%D0%B0-2B2B2B?style=for-the-badge" alt="Архітектура"></a>
  &nbsp;
  <a href="https://nikifor3663636.github.io/chudoskan/prezentaciya/"><img src="https://img.shields.io/badge/%D0%9F%D1%80%D0%B5%D0%B7%D0%B5%D0%BD%D1%82%D0%B0%D1%86%D1%96%D1%8F-FF7500?style=for-the-badge" alt="Презентація"></a>
</p>

<p align="center">
  <a href="docs/media/chudoskan-promo.mp4">
    <img src="docs/media/chudoskan-promo.gif" alt="ЧудоСкан за 30 секунд" width="780">
  </a>
</p>

<table>
<tr>
<td width="33%" valign="top">

### 📷 Скан
Камера читає штрихкод — відкривається картка, як на сайті: фото, ціна, акція, опис.

</td>
<td width="33%" valign="top">

### 📦 Залишки
«У вашому магазині: 3 шт» і скільки в інших магазинах міста — точні числа з 1С.

</td>
<td width="33%" valign="top">

### 🏷 Цінники
Одна кнопка — цінник, як у 1С: на Brother по Wi-Fi або на Godex через ПК.

</td>
</tr>
</table>

> **Презентація для керівництва й магазинів:** [nikifor3663636.github.io/chudoskan/prezentaciya](https://nikifor3663636.github.io/chudoskan/prezentaciya/)
> (13 слайдів: що вміє, скріни, чому вигідно й скільки коштує) · [PDF](docs/prezentaciya/ChudoSkan-prezentaciya.pdf)

**Зміст** · [Як це працює](#-як-це-працює) · [Встановлення](#-встановлення) · [Можливості](#-можливості) ·
[Друк](#-друк) · [Залишки мережі](#-залишки-мережі) · [Адмінка](#-адмінка) · [Звіт для керівництва](#-звіт-для-керівництва) ·
[Ролі](#-ролі) · [Для розробника](#-для-розробника) ·
[Безпека](#-безпека) · [Дорожня карта](#-дорожня-карта)

---

## 🧭 Як це працює

```mermaid
flowchart LR
    seller(["👤 Продавець"]) --> app["📱 ЧудоСкан<br/>Android · iPhone · веб"]
    admin(["🧑‍💼 Адмін"]) -->|"адмінка /stock/"| stock["💻 Адмінка<br/>GitHub Pages"]
    lead(["👔 Керівництво"]) -->|"звіт /team/"| team["📊 Звіт для керівництва"]

    app -->|"ціна · фото · наявність"| site[("🌐 chudo-ostriv.com.ua")]
    app & stock & team <-->|"вхід"| auth[("🔑 Supabase Auth<br/>Firebase — перенесення")]
    app & stock & team <-->|"дані · права"| sb[("🐘 Supabase<br/>Postgres + RLS")]
    app -->|"Wi-Fi · порт 9100"| brother["🖨 Brother<br/>цінники A4"]
    sb -->|"завдання друку"| pc["💻 ЧудоСкан Друк<br/>ПК магазину"]
    pc -->|USB| godex["🏷 Godex<br/>етикетки 40×24"]

    classDef brand fill:#FF7500,stroke:#C25500,color:#fff;
    classDef store fill:#FFF3E8,stroke:#FF7500,color:#5A2A00;
    classDef dev fill:#F4F4F4,stroke:#888,color:#222;
    class app,stock brand;
    class site,auth,sb store;
    class brother,godex,pc,team dev;
```

| Частина | Хто користується | Що робить |
|---|---|---|
| **📱 Застосунок** | Продавці й адміни | Скан, пошук, залишки, цінники, замовлення |
| **💻 Адмінка `/stock/`** | Адміни мережі, магазину й залишків | Співробітники, магазини, принтери, ПК, імпорт 1С, безпека, журнал |
| **📊 Звіт `/team/`** | Керівництво | Окремий вхід: співробітники за період, візити, дії, Excel |
| **🔑 Вхід** | Усі клієнти | Supabase Auth (номер + пароль). Акаунт лише з Firebase переноситься `auth-migrate` |
| **🐘 Supabase** | — (хмара) | Дані мережі й права RLS |
| **💻 ЧудоСкан Друк** | Комп'ютер з принтером | Працює у фоні, бере завдання з черги й друкує |

## 📲 Встановлення

<img src="docs/qr-install.png" width="140" align="right" alt="QR-код сторінки встановлення">

Відкрий **[nikifor3663636.github.io/chudoskan](https://nikifor3663636.github.io/chudoskan/)** на телефоні
або наведи камеру на QR-код — сторінка сама покаже потрібну кнопку.

| Пристрій | Як поставити |
|---|---|
| 🤖 **Android 8.0+** | APK з [останнього релізу](https://github.com/Nikifor3663636/chudoskan/releases/latest); нова версія ставиться поверх старої |
| 🍏 **iPhone** | [Відкрити в Safari](https://nikifor3663636.github.io/chudoskan/app/) → «Поділитися» → «На екран „Додому“» |
| 💻 **ПК з Godex** | «ЧудоСкан Друк» — [3 кроки, без прав адміністратора](printer/README.md) |

```mermaid
flowchart LR
    a["1 · Реєстрація<br/>ім'я, телефон, пароль, магазин"] --> b["2 · Адмін<br/>підтверджує"] --> c["3 · Вхід<br/>телефон + пароль, без SMS"]
    classDef step fill:#FFF3E8,stroke:#FF7500,color:#5A2A00;
    class a,b,c step;
```

### 🏷 Штрихкоди в довіднику 1С

Стан на 01.12.2026 (довідник номенклатури, 50 400 товарів). Товари без штрихкоду
знаходяться за кодом 1С і артикулом, але не скануються — штрихкоди треба додати в 1С.

| Код 1С | Усього | Зі штрихкодом | Без штрихкоду |
|---|---:|---:|---:|
| BOC… | 50 315 | 15 274 | **35 041** |
| BUK… | 53 | 10 | **43** |
| ODR… | 19 | 4 | **15** |
| DPK… | 13 | 6 | **7** |
| **Разом** | **50 400** | **15 294** | **35 106** |

## ✨ Можливості

| Головний екран | Картка товару | Наявність у магазинах | Залишки |
|:-:|:-:|:-:|:-:|
| <img src="docs/screenshots/01-home.png" width="185" alt="Головний екран"> | <img src="docs/screenshots/02-product.png" width="185" alt="Картка товару"> | <img src="docs/screenshots/03-shops.png" width="185" alt="Наявність у магазинах"> | <img src="docs/screenshots/04-stock.png" width="185" alt="Залишки"> |

- **Пошук** — за штрихкодом, артикулом, кодом 1С (`BOC022446`) або назвою.
- **Картка товару** — як на сайті: фото, ціна, стара ціна, опис; кнопка **«Цінник»**.
- **Залишки** — свій магазин і магазини міста з кількостями з 1С; дату оновлення видно завжди.
- **Пакет цінників** — вибрати товари або взяти змінені з минулого завантаження → один документ.
- **Замовлення** — самовивіз: «Нові → Збираю → Готові», збирання сканером.
- **Кошик покупця** — скан товарів підряд → кількість, ціни з сайту (з акціями) і сума; «Показати касиру» —
  штрихкоди по одному на весь екран. Далі — оплата й фіскальний чек через ПРРО.
- **Нижня панель** — `Пошук · Замовлення · 📷 · Залишки · Профіль`.

## 🖨 Друк

```mermaid
flowchart LR
    tag["🏷 Цінник у картці<br/>або пакет із «Залишків»"] --> render["Один малюнок:<br/>що бачиш — те й друкується"]
    render -->|"A4 · PCL 300 dpi"| wifi["Wi-Fi магазину"] --> brother["🖨 Brother"]
    render -->|"40×24 · EZPL або A4 через ПК"| queue[("Черга print_jobs")] --> pc["💻 ЧудоСкан Друк"] --> godex["🏷 Godex / принтер ПК"]

    classDef brand fill:#FF7500,stroke:#C25500,color:#fff;
    classDef soft fill:#FFF3E8,stroke:#FF7500,color:#5A2A00;
    class render brand;
    class wifi,queue,pc soft;
```

| Шаблон | Принтер | На аркуш |
|---|---|---|
| Етикетка 40×24 | Godex | рулон |
| Цінник 68×38 | Brother | 20 альбомно · 21 книжно |
| Крупногабарит 140×100 | Brother | 4 альбомно |
| Крупногабарит 148×105 | Brother | 2 книжно |

- Штрихкод, код, артикул і ціна — **з 1С** (роздрібна ціна магазину). Немає ціни магазину — цінник не друкується.
  Стара ціна з сайту закреслюється, коли на сайті акція.
- Обраний принтер не відповідає (USB вийняли, ПК вимкнено) — застосунок **питає**, а не друкує мовчки на іншому.
- Телефон сам знаходить принтери в мережі магазину; «Принтери» бачать лише адміни.

## 📦 Залишки мережі

Адмін мережі раз на день завантажує один звіт 1С — і в усіх 46 магазинах видно точні залишки.

```mermaid
sequenceDiagram
    autonumber
    actor A as 🧑‍💼 Адмін мережі
    participant C as 1С
    participant App as 📱 ЧудоСкан
    actor P as 👤 Продавець
    participant S as 🐘 Supabase
    A->>C: «Ведомость по партиям товаров на складах», «по» = сьогодні
    C-->>A: .xlsx — склади в колонках
    A->>App: адмінка /stock/ або телефон → файл
    App->>App: розбір звіту
    App->>S: stock_upload_begin / chunk / commit
    P->>App: скан штрихкоду
    App->>S: один рядок товару
    S-->>App: свій магазин + магазини міста
```

<details>
<summary><b>Налаштування звіту в 1С</b> (один раз, далі — «Восстановить значения»)</summary>

| Налаштування | Значення |
|---|---|
| Группировки строк | **Номенклатура** |
| Группировки колонок | **Склад** |
| Показатели | **Штрих код**, **Конечный остаток → Количество** |
| Дополнительные поля | **Код**, **Артикул** |
| Отбор | склади мережі, без «&lt;Пустое значение&gt;» |
| Период «по» | **сьогодні** |
| Збереження | **Файл → Сохранить как → .xlsx** |

</details>

Захист від помилок: магазин без жодного товару у файлі **не обнуляється**; товарів менше половини від
минулого разу — застосунок **перепитає**; новий склад — питання **«Який це магазин?»** з підказкою.

**З комп'ютера:** жива адмінка — [nikifor3663636.github.io/chudoskan/stock/](https://nikifor3663636.github.io/chudoskan/stock/).
Залишки, новинки, акції, ціни магазину й номенклатуру завантажує адмін залишків або мережі.
Продавці залишки тільки бачать.

## 💻 Адмінка

Жива адмінка мережі — **GitHub Pages `/stock/`**:
[nikifor3663636.github.io/chudoskan/stock/](https://nikifor3663636.github.io/chudoskan/stock/).
Вхід тим самим номером і паролем, що в застосунку.

Сюди входять адмін мережі, адмін магазину, адмін залишків і співробітник із правом блокувати персонал.
Розділи залежать від ролі: огляд, товари, імпорт 1С, магазини, співробітники, запити пароля, принтери,
комп'ютери, стрічка дій, прив'язка пристроїв, події безпеки, журнал, повідомлення й налаштування мережі.

## 📊 Звіт для керівництва

Окрема сторінка **[nikifor3663636.github.io/chudoskan/team/](https://nikifor3663636.github.io/chudoskan/team/)**
з **своїм входом**, окремим від адмінки. «Вийти» закриває лише цю сторінку в цьому браузері.

Номер і пароль ті самі, що в застосунку. Звіт бачать адмін мережі й співробітники з позначкою «Керівництво»
(уся мережа); керуючий і заступник із «Журналом дій свого магазину» — свій магазин.
Період, пошук, магазин, картка співробітника й експорт в Excel.

## 👥 Ролі

```mermaid
flowchart LR
    e["👤 Співробітник<br/>скан · залишки · цінники · замовлення"]
    a["🏪 Адмін магазину<br/>+ свої співробітники · принтери · ПК з Godex"]
    s["🌐 Адмін мережі<br/>+ усі магазини · залишки мережі · журнал дій"]
    e --> a --> s
    classDef r fill:#FFF3E8,stroke:#FF7500,color:#5A2A00;
    classDef top fill:#FF7500,stroke:#C25500,color:#fff;
    class e,a r;
    class s top;
```

| Роль | Як призначити |
|---|---|
| Співробітник | Реєструється сам, підтверджує адмін магазину або мережі |
| Адмін магазину (`admin`) | Адмін мережі в адмінці `/stock/` |
| Адмін мережі (`super_admin`) · адмін залишків (`stock_admin`) | Адмінка `/stock/` (власник мережі) або Supabase Dashboard |
| Керівництво (`leadership`) | Адмін мережі в картці співробітника на `/stock/` |

## 🛠 Для розробника

```mermaid
flowchart TB
    subgraph clients["Клієнти"]
        app["app/<br/>Android · Kotlin · Compose"]
        shared["shared/<br/>Kotlin Multiplatform<br/>iPhone + веб (Wasm)"]
        admin["web-stock/<br/>адмінка /stock/<br/>і звіт /team/"]
        printer["printer/<br/>C# .NET 8 · WinForms"]
    end
    core[["core/<br/>Rust: штрихкоди, GraphQL сайту,<br/>наявність, захист від блокувань"]]
    proxy["proxy/<br/>Cloudflare Worker<br/>CORS для веб-версії"]
    sb[("Supabase<br/>Auth + Postgres RLS")]

    app -- UniFFI --> core
    shared -- "C ABI · JSON" --> core
    shared -. веб .-> proxy
    app -.-> sb
    shared -.-> sb
    admin -.-> sb
    printer -.-> sb

    classDef brand fill:#FF7500,stroke:#C25500,color:#fff;
    classDef soft fill:#FFF3E8,stroke:#FF7500,color:#5A2A00;
    class core brand;
    class proxy,sb soft;
```

| Папка | Що всередині |
|---|---|
| [`core/`](core) | 🦀 Rust-ядро без мережі: запити й розбір відповідей сайту, EAN/UPC, міста |
| [`app/`](app) | 🤖 Android: `data/` · `print/` · `ui/{home,scan,results,product,stock,orders,admin,auth,profile}` |
| [`shared/`](shared) | 🍏🌐 Kotlin Multiplatform: екрани iPhone і веб-версія, Supabase Auth і REST |
| [`printer/`](printer) | 💻 «ЧудоСкан Друк»: Core, тести, WinForms, установник Inno Setup |
| [`supabase/`](supabase) | 🐘 Supabase: схема й RLS (`migrations/`), pgTAP-тести прав (`tests/`), Edge Functions `auth-migrate`, `ensure-role`, `reset-password` |
| [`security/`](security) | 🛡 Шлюз прив'язки телефону (Render) |
| [`scripts/`](scripts) | Перенесення Firestore → Supabase, `backfill-role`, вигрузка 1С `upload-stock-csv` (`npm test`) |
| [`rules-tests/`](rules-tests) | 🔒 Тести закритих `firestore.rules` на емуляторі (шлях відкату) |
| [`proxy/`](proxy) | ☁️ Посередник Cloudflare Workers (сайт мережі не віддає CORS) |
| [`web-stock/`](web-stock) | 💻 Жива адмінка `/stock/` і звіт `/team/` (`npm test`, `npm run build`) |
| [`docs/`](docs) | Сторінка встановлення, відео, знімки екрана |

<details>
<summary><b>🤖 Android</b></summary>

JDK 21, Android SDK + NDK, Rust, `cargo-ndk`. Шлях до проєкту — лише латиницею.

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo install cargo-ndk
./gradlew :app:lintDebug :app:testDebugUnitTest :app:assembleRelease
```

Ядро не мінялося — `-PskipRust=true`. Знімки дизайну — `./gradlew :app:recordPaparazziDebug`.
Тег `vX.Y` — CI збирає APK і публікує реліз.

</details>

<details>
<summary><b>💻 ЧудоСкан Друк</b></summary>

```bash
dotnet test printer/ChudoScan.Print.Tests
dotnet publish printer/ChudoScan.Print -c Release -r win-x64 --self-contained -p:PublishSingleFile=true
```

Тег `printer-vX.Y.Z` — установники x64 і x86 у релізі. Деталі — [printer/README.md](printer/README.md).

</details>

<details>
<summary><b>🐘 Supabase</b></summary>

Проєкт `chudoskan` (eu-central-1). Живі клієнти входять через Supabase Auth; старі токени Firebase ще приймаються.
Пароль бази й секретні ключі — у `.env.local` (не в git).

```bash
supabase link --project-ref wbboztsxzuxfocdqjyzk
supabase db push                                  # міграції supabase/migrations
supabase start && supabase test db                # pgTAP-тести прав (як у CI, потрібен Docker)
supabase functions deploy auth-migrate --no-verify-jwt
supabase functions deploy ensure-role --no-verify-jwt
supabase functions deploy reset-password --no-verify-jwt   # скидання пароля адміном магазину
```

Де дані — **`BACKEND = supabase`** за замовчуванням. Відкат — **`BACKEND=firestore`** і повторна збірка,
але Firestore зараз **закритий**: правила забороняють читання й запис. Повернути Firestore можна лише разом
із попередніми правилами з історії git. У CI порожня змінна репозиторію `BACKEND` означає `supabase`.
Адмін мережі / залишків: `users.super_admin` / `stock_admin` = true.

</details>

<details>
<summary><b>🔒 Firestore (закритий шлях відкату)</b></summary>

```bash
cd rules-tests && npm ci && npm test      # емулятор запускається сам (потрібна Java)
```

Поточні [`firestore.rules`](firestore.rules) забороняють будь-яке читання й запис. Публікувати старі правила —
лише разом із рішенням повернути `BACKEND=firestore`.

</details>

<details>
<summary><b>🦀 Ядро · 🌐 веб · 🍏 iPhone</b></summary>

```bash
cd core && cargo fmt --check && cargo clippy --all-targets -- -D warnings && cargo test
./gradlew :shared:wasmJsBrowserDistribution       # веб-версія → GitHub Pages
bash scripts/build-ios-core.sh                    # ядро для iPhone
```

</details>

<details>
<summary><b>🔥 Firebase (перенесення акаунтів)</b></summary>

Живий вхід клієнтів — Supabase Auth. Firebase лишається, щоб `auth-migrate` перевірив пароль акаунта,
який ще не перенесено, і щоб стара сесія Firebase працювала до вимкнення.

1. Android-застосунок `com.chudoostriv.app`; `google-services.json` → `app/` (у git не потрапляє;
   для CI — секрет `GOOGLE_SERVICES_JSON`). Потрібен для резерву Firestore і для перенесення.
2. **Authentication → Sign-in method:** **Email/Password** (логін з номера) і **Anonymous**
   (старий вхід «ЧудоСкан Друк»; новий ПК отримує логін через `auth-migrate`).
3. Ролі мережі ставляться в Supabase (`users.super_admin` / `stock_admin`), не в консолі Firebase.

</details>

| CI | Що перевіряє |
|---|---|
| [`android.yml`](.github/workflows/android.yml) | Rust fmt · clippy · test → lint → unit-тести → APK |
| [`supabase.yml`](.github/workflows/supabase.yml) | Міграції Supabase + pgTAP-тести прав на локальній базі |
| [`rules.yml`](.github/workflows/rules.yml) | Закриті правила Firestore на емуляторі |
| [`security.yml`](.github/workflows/security.yml) | Шлюз прив'язки телефону: fmt · clippy · test |
| [`printer.yml`](.github/workflows/printer.yml) | .NET-тести → установники x64/x86 → перевірка на приватні ключі |
| [`ios.yml`](.github/workflows/ios.yml) · [`pages.yml`](.github/workflows/pages.yml) | Збірка iPhone · GitHub Pages: встановлення, веб, `/stock/`, `/team/` |
| [`gateway-keepalive.yml`](.github/workflows/gateway-keepalive.yml) | Будить шлюз пристроїв у робочі години |

Як усе влаштовано всередині — **[ARCHITECTURE.md](ARCHITECTURE.md)**.

## 🔒 Безпека

- Доступ вирішує **сервер**: RLS-політики Supabase ([`supabase/migrations`](supabase/migrations)) — ролі, свій магазин,
  колонки за білим списком; приймаються токени Supabase Auth цього проєкту і, поки Firebase не вимкнено, токени
  нашого Firebase. Перевірені [pgTAP-тестами](supabase/tests/rls.test.sql).
- **Firestore закритий:** [`firestore.rules`](firestore.rules) забороняють читання й запис. Живі дані — у Supabase; Firestore лишається шляхом відкату.
- Вхід `/stock/` і `/team/` зберігається окремо: вихід зі звіту не виходить з адмінки.
- ПК магазину після `auth-migrate` має власний логін і отримує права лише свого магазину після підключення кодом;
  «Відключити» одразу закриває доступ.
- Жодних ключів сервісних акаунтів, паролів і токенів у репозиторії, програмах і журналах.
- Дії адмінів пишуться в журнал `admin_log`.
- Знайшли вразливість? Повідомте приватно — **[SECURITY.md](SECURITY.md)**.

## 🗺 Дорожня карта

- [x] Скан, ціна й наявність із сайту
- [x] Залишки всієї мережі з 1С, «У магазинах міста»
- [x] Цінники з даними 1С, A4 книжно й альбомно, пакетний друк
- [x] Godex через «ЧудоСкан Друк» без ключів і без прав адміністратора
- [x] Ролі й «Адміністрування мережі»
- [x] Кошик покупця: скан підряд, сума, «Показати касиру»
- [x] Залишки без інтернету: офлайн-копія свого магазину на телефоні
- [x] Веб для iPhone (Safari) на GitHub Pages `/app/`
- [x] Дані в Supabase, Firestore закритий як шлях відкату
- [x] Жива адмінка GitHub Pages `/stock/`
- [x] Звіт для керівництва `/team/` з окремим входом
- [x] Презентація для керівництва й магазинів

### Що залишилось (стан на 21.12.2026)

**Веб / iPhone**
- [x] Cloudflare Pages: той самий домен для застосунку й посередника сайту, коли в репозиторії є секрети `CLOUDFLARE_API_TOKEN` і `CLOUDFLARE_ACCOUNT_ID`. Жива сторінка встановлення, веб, адмінка й звіт — GitHub Pages.
- [x] Прибрати «Планування магазину» з вебу повністю.
- [ ] «Принтери» у вебі: браузер не шукає Brother у Wi-Fi — це робить Android-телефон. Друк із вебу йде через ПК магазину.

**Адмінка**
- [ ] Посилання на звіт `/team/` у бічному меню адмінки `/stock/`.

**Інше**
- [ ] Оплата з кошика: фіскальний чек через ПРРО, картка / готівка
- [ ] Замовлення з сайту замість демо-даних, сповіщення

---

<p align="center">
  <sub>Дані про товари — з сайту <a href="https://chudo-ostriv.com.ua">chudo-ostriv.com.ua</a>. «Чудо Острів» — товарний знак мережі.</sub>
</p>
