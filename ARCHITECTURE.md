# Архітектура ЧудоСкан

З чого складається ЧудоСкан, як частини пов'язані і чому вони влаштовані саме так.
Встановлення й збірка — у [README](README.md).

**Зміст** · [1. Огляд](#1-огляд) · [2. Модулі](#2-модулі) · [3. Rust-ядро](#3-rust-ядро) ·
[4. Мости ядра](#4-мости-ядра) · [5. Android](#5-android) · [6. iPhone і веб](#6-iphone-і-веб) ·
[7. Пошук товару](#7-пошук-товару) · [8. Дані: Supabase](#8-дані-supabase-postgres-вхід--supabase-auth) · [9. Вхід і ролі](#9-вхід-і-ролі) ·
[10. Залишки мережі](#10-залишки-мережі) · [11. Адмінка `/stock/` і звіт `/team/`](#11-адмінка-stock-і-звіт-team) · [12. Друк](#12-друк) · [13. ЧудоСкан Друк](#13-чудоскан-друк) ·
[14. Збірка і CI](#14-збірка-і-ci) · [15. Тести](#15-тести) · [16. Рішення](#16-рішення) · [17. Обмеження](#17-обмеження)

---

## 1. Огляд

Продавець сканує штрихкод і за секунду бачить ціну, залишок у своєму магазині й у магазинах міста,
а цінник друкується однією кнопкою.

**Три принципи:**

| | Принцип | Навіщо |
|---|---|---|
| 🦀 | **Одна логіка даних сайту** — на Rust | Однаково працює на Android, iPhone і в вебі; тести на справжніх відповідях сайту |
| 🧪 | **Ядро без вводу-виводу** | Rust не ходить у мережу: будує запити й розбирає відповіді — легко тестувати |
| 🔒 | **Права вирішує сервер** | Кожен доступ до даних перевіряють RLS-політики Supabase, покриті pgTAP-тестами |

```mermaid
flowchart LR
    subgraph people["Люди"]
        seller(["👤 Продавець"])
        admin(["🧑‍💼 Адмін"])
    end
    subgraph clients["Клієнти"]
        android["📱 Android<br/>app/"]
        ios["🍏 iPhone · 🌐 веб<br/>shared/"]
        pc["💻 ЧудоСкан Друк<br/>printer/"]
        adminui["💻 Адмінка /stock/<br/>і звіт /team/<br/>web-stock/"]
    end
    core[["🦀 Rust-ядро<br/>core/"]]
    site[("🌐 chudo-ostriv.com.ua<br/>GraphQL · наявність")]
    sb[("🐘 Supabase<br/>Auth · Postgres RLS")]
    proxy["☁️ Cloudflare Worker<br/>proxy/"]
    brother["🖨 Brother"]
    godex["🏷 Godex"]

    seller & admin --> android & ios
    admin --> adminui
    android & ios --> core
    android --> site
    ios -->|веб| proxy --> site
    android & ios & pc & adminui --> sb
    android -->|"TCP 9100"| brother
    pc -->|"RAW у спулер"| godex

    classDef brand fill:#FF7500,stroke:#C25500,color:#fff;
    classDef soft fill:#FFF3E8,stroke:#FF7500,color:#5A2A00;
    class core brand;
    class site,sb,proxy soft;
```

## 2. Модулі

| Модуль | Мова | Призначення |
|---|---|---|
| [`core/`](core) | Rust | Запити до сайту й розбір відповідей, штрихкоди EAN/UPC, міста, розпізнавання блокувань |
| [`app/`](app) | Kotlin, Jetpack Compose | Android: сканер, пошук, картка, залишки, друк, замовлення, адміністрування |
| [`shared/`](shared) | Kotlin Multiplatform, Compose Multiplatform | Екрани iPhone і веб-версії (Wasm), Supabase Auth і REST |
| [`iosApp/`](iosApp) | Swift | Тонка оболонка iPhone для екранів `shared` |
| [`web-stock/`](web-stock) | JavaScript | Жива адмінка GitHub Pages `/stock/` і звіт `/team/` |
| [`printer/`](printer) | C#, .NET 8, WinForms | «ЧудоСкан Друк» — друк з ПК магазину |
| [`supabase/`](supabase) | SQL, Deno | Схема, RLS, pgTAP, Edge Functions `auth-migrate`, `ensure-role`, `reset-password` |
| [`security/`](security) | Rust | Шлюз прив'язки телефону |
| [`proxy/`](proxy) | JavaScript | Cloudflare Worker: CORS для веб-версії (білий список шляхів) |
| [`firestore.rules`](firestore.rules) · [`rules-tests/`](rules-tests) | Rules, JS | Firestore закритий: правила забороняють усе; тести на емуляторі |
| [`docs/`](docs) | HTML | Сторінка встановлення (GitHub Pages), відео, знімки |

Залежності спрямовані лише всередину: клієнти залежать від ядра, ядро не знає про клієнтів.

## 3. Rust-ядро

| Файл | Що робить |
|---|---|
| `barcode.rs` | Тип вводу (EAN-13, EAN-8, UPC-A, артикул, текст), контрольна цифра, смуги EAN-13 для цінника |
| `graphql.rs` | Тіла запитів Magento GraphQL (через `variables`) і розбір відповідей; точний збіг артикула |
| `shops.rs` | Розбір HTML наявності по магазинах |
| `upc.rs` | Відповідь UPCitemdb → імовірні артикули з назви |
| `guard.rs` | Сторінка перевірки Cloudflare, 403/429/503 |
| `regions.rs` · `urls.rs` · `model.rs` | Міста сайту, адреси, спільні типи |
| `ffi_c.rs` | C-інтерфейс для iPhone: `chudo_call(метод, JSON)` |

Функції чисті: на вхід рядок — на вихід значення або `CoreError`. У релізі `opt-level = "z"`, LTO,
`panic = "abort"`: бібліотека для arm64 — близько 1,5 МБ.

## 4. Мости ядра

| | Android | iPhone |
|---|---|---|
| Механізм | [UniFFI](https://mozilla.github.io/uniffi-rs/) → Kotlin-обгортка | C ABI → Kotlin/Native `cinterop` |
| Бібліотека | `libchudo_core.so` (cargo-ndk, 3 ABI) | `libchudo_core.a` (статична) |
| Виклик | Типізовані функції | Одна функція `chudo_call("method", "{json}")` |

UniFFI не генерує код для Kotlin/Native, тому для iPhone — JSON-міст. Щоб моделі по обидва боки
не розійшлися, `CoreContractTest` проганяє Kotlin-моделі `shared` через справжнє ядро.

```mermaid
sequenceDiagram
    participant UI as Екран (Kotlin)
    participant Core as Core.kt
    participant Rust as chudo_call (Rust)
    UI->>Core: parseSearch(body, query)
    Core->>Rust: "parse_search", {"json": body, "query": q}
    Rust-->>Core: {"ok": [ProductSummary…]}
    Core-->>UI: List<ProductSummary>
```

## 5. Android

Звичайні шари Compose-застосунку, без DI-фреймворку: усі залежності створює `ChudoApp`.

```mermaid
flowchart TB
    subgraph ui["ui/ — екрани Compose"]
        direction LR
        home["home"]
        scan["scan"]
        results["results"]
        product["product"]
        stock["stock"]
        orders["orders"]
        admin["admin"]
        profile["profile"]
    end
    vm["ViewModel + StateFlow"]
    subgraph data["data/"]
        site["SiteClient<br/>OkHttp + WebView"]
        net["NetworkStockRepository<br/>залишки мережі"]
        auth["AuthRepository"]
        parser["Звіт 1С<br/>xlsx · csv"]
    end
    subgraph print["print/"]
        resolver["PrinterResolver"]
        render["LabelRenderer"]
        tr["TCP 9100 · USB OTG · черга для ПК"]
    end
    ui --> vm --> data
    ui --> print
    site --> core[["uniffi.chudo_core"]]
    render --> core
    resolver --> tr

    classDef brand fill:#FF7500,stroke:#C25500,color:#fff;
    class core brand;
```

- **Камера:** CameraX + ML Kit Barcode; код приймається, якщо збігся у двох кадрах поспіль.
- **Мережа:** OkHttp; якщо Cloudflare повернув сторінку перевірки — повтор через невидимий WebView.
- **Стан:** `StateFlow` у ViewModel, у Compose — `collectAsStateWithLifecycle`.
- **Дизайн:** стиль «Mine», світла й темна тема, фірмовий помаранчевий `#FF7500`.
- **Навігація:** `Пошук · Замовлення · 📷 · Залишки · Профіль`.

## 6. iPhone і веб

Екрани пишуться один раз на Kotlin (Compose Multiplatform) і малюються на iPhone та у браузері (Wasm).
Платформне — через `expect`/`actual`:

| `expect` | Android | iPhone | Веб |
|---|---|---|---|
| Сховище | SharedPreferences | `NSUserDefaults` | `localStorage` |
| HTTP | Ktor + OkHttp | Ktor + Darwin | Ktor + fetch через `proxy/` |
| Сканер | — | AVFoundation | фото камерою |

Вхід і дані на iPhone та в вебі — **через REST** (Supabase Auth `/auth/v1`, PostgREST; стара сесія —
Firebase REST): модуль лишається чистим Kotlin без CocoaPods. Проєкт Xcode генерує XcodeGen з `iosApp/project.yml`.
Жива веб-версія продавця — GitHub Pages `/app/`.

## 7. Пошук товару

Сайт не індексує штрихкоди, тому пошук — ланцюжок кроків, і кожен видно користувачу.

```mermaid
flowchart TD
    in["Ввід: штрихкод · артикул · назва"] --> saved{"Штрихкод уже прив'язано?"}
    saved -->|так| card
    saved -->|ні| site["GraphQL search на сайті"]
    site -->|"точний збіг артикула"| card["Картка товару"]
    site -->|ні| upc["UPCitemdb → артикули з назви"] --> site2["GraphQL по кожному"]
    site2 -->|"знайшли → «Запам'ятати?»"| card
    site2 -->|ні| text["Пошук за назвою → список"]
    card --> avail["Наявність на сайті: є / немає"]
    card --> qty["Кількість з 1С: таблиця stock<br/>свій магазин і місто"]

    classDef brand fill:#FF7500,stroke:#C25500,color:#fff;
    class card brand;
```

Пошук за **кодом 1С** (`BOC022446`) і артикулом із залишків — на вкладці «Залишки»
(запит `stock` за полями `code` / `article`).

| Що | Як |
|---|---|
| Пошук, картка | `POST /graphql`, заголовок `Store: ua` |
| Артикул | поле `external_id` |
| Наявність | `GET /ua/multiwarehouse/shops/index/?id={id}&region={код}` |
| Штрихкод → товар | збережена прив'язка, далі `api.upcitemdb.com` (≈100 запитів на добу) |

## 8. Дані: Supabase (Postgres), вхід — Supabase Auth

Живі клієнти працюють із Supabase. **Вхід — Supabase Auth** (номер + пароль). Firebase лишається для
перенесення: якщо вхід у Supabase не вдався, `auth-migrate` перевіряє пароль у Firebase і створює
користувача Supabase з тим самим паролем. Стара сесія Firebase ще приймається, поки Firebase не вимкнуть.
Усі дані — у Postgres проєкту Supabase `chudoskan` (eu-central-1).

Перемикач **`BACKEND = supabase`** за замовчуванням
(Android: `-Pbackend=` / `BuildConfig.BACKEND`; shared: `FirebaseConfig.BACKEND`; `/stock/`: `window.CHUDO_BACKEND`;
ЧудоСкан Друк: `appsettings.json` «backend»; у CI — змінна репозиторію `BACKEND`). Порожньо — `supabase`.
**Firestore — закритий шлях відкату:** `BACKEND=firestore` і повторна збірка, плюс повернення попередніх
`firestore.rules` з історії git. Поточні правила забороняють будь-яке читання й запис.

```mermaid
flowchart LR
    login["🔑 Supabase Auth<br/>номер + пароль"] -->|"немає акаунта"| mig["auth-migrate<br/>перевірка пароля у Firebase"]
    mig --> login
    login -->|"JWT Supabase"| pg[("🐘 Supabase Postgres<br/>RLS")]
    old["Стара сесія Firebase"] -->|"Third-Party Auth"| pg
    app["📱 Android · iOS · веб"] --> pg
    web["💻 /stock/ · /team/"] --> pg
    pc["🖨 ЧудоСкан Друк"] -->|"PostgREST + Realtime"| pg
    cron["⏱ pg_cron"] --> pg
```

| Таблиця | Що | Хто пише | Хто читає |
|---|---|---|---|
| `users` | анкета, `approved`, `blocked`, `admin`, `super_admin`, `stock_admin`, `leadership` | сам (анкета), адмін (права); власник мережі — адмінів мережі | сам, адмін свого магазину, адмін мережі |
| `shops` · `printers` | адреса, `code1c`, `printer_subnets`; реєстр принтерів (pk `shop_id, id`) | телефони магазину (upsert ip/last_seen), адмін (назва, щільність, швидкість, видалення) | співробітники магазину |
| `stock` · `stores` · `stock_uploads` (view `meta_stock`) | `q jsonb` «код магазину → кількість» | лише RPC `stock_upload_*`, `stores_upsert`, `store_link` | усі підтверджені |
| `nomenclature` · `store_prices` · `product_highlights` | довідник 1С, ціни магазину, новинки й акції | адмін залишків / мережі через RPC завантаження | підтверджені; ціни — за налаштуванням мережі |
| `device_pairing` · `devices` | код ПК; підключений ПК | ПК (код), адмін — RPC `device_pair`; «Відключити» = `delete devices` | ПК — лише своє |
| `agents` · `print_jobs` | пульс ПК; завдання `queued → printing → done/error` | ПК (пульс, статус), співробітник (завдання) | магазин; завдання — автор і ПК-адресат |
| `admin_log` · `security_events` · `staff_activity` | журнал адмінки, події безпеки, дії в застосунку | адміни й сервер | адмін мережі; стрічка й `/team/` — за правом журналу |

- **Права** — RLS (`supabase/migrations`), хелпери `app.uid()`, `me()`, `is_approved()`,
  `works_at()`, `is_shop_admin()`, `is_super()`, `is_stock_admin()`, `device_shop()`, `firebase_ok()`.
  `app.uid()` для перенесеного акаунта бере `app_metadata.fb_uid`, інакше id Supabase.
  Токен має бути нашого Supabase Auth або, поки Firebase не вимкнено, нашого Firebase
  (`iss = https://securetoken.google.com/chudoostriv`, `aud = chudoostriv`). Тести — `supabase/tests` (pgTAP),
  CI — `supabase.yml`.
- **Стара сесія Firebase:** Edge Function `ensure-role` ставить лише `role = authenticated`.
  Живий вхід Supabase Auth уже має цю роль.
- **«Працювати як у магазині ЧО NN»** — superAdmin і так бачить усі магазини; поточний магазин клієнт тримає в сесії,
  для запитів є заголовок `x-act-shop` (`acting_shop()`), `users.shop_id` не змінюється.
- **Прив'язка телефону:** коли її ввімкнено, `firebase_ok()` вимагає сесію підтвердженого пристрою
  (`X-Device-Session`). Шлюз — `security/`, розгортання — `render.yaml`.

### Firestore: закритий шлях відкату

Живі клієнти Firestore не читають. Нижче — як дані лежали до закриття; схема Supabase повторює ці сутності.

```mermaid
flowchart LR
    users["users/{uid}<br/>анкета · approved · admin<br/>superAdmin · stockAdmin"]
    shops["shops/{shopId}<br/>адреса · code1C · printerSubnets"]
    printers["shops/{shopId}/printers/{id}<br/>реєстр принтерів"]
    stock["stock/{штрихкод}<br/>q: {«22»: 1, …} · name · code · article"]
    stores["stores/{код ЧО}<br/>назва · місто · shopId"]
    meta["meta/stock<br/>коли й хто оновив"]
    devices["devices/{uid ПК}<br/>shopId"]
    pairing["devicePairing/{код}<br/>15 хв"]
    agents["agents/{uid ПК}<br/>пульс · Godex · черга"]
    jobs["printJobs/{id}<br/>queued → printing → done"]
    log["adminLog/{id}"]

    users --> shops --> printers
    stores --> shops
    stock --> stores
    pairing --> devices --> agents
    jobs --> agents
```

| Колекція | Хто пише | Хто читає |
|---|---|---|
| `users` | сам (анкета), адмін (права) | сам, адмін свого магазину, адмін мережі |
| `shops` · `printers` | адмін магазину / мережі, телефони (реєстр) | співробітники магазину |
| `stock` · `stores` · `meta` | адмін залишків / мережі | усі підтверджені |
| `devicePairing` · `devices` | ПК (код), адмін (підтвердження) | адмін, сам ПК |
| `agents` · `printJobs` | ПК (пульс, статус), співробітник (завдання) | магазин, ПК-адресат |
| `adminLog` | адміни | адмін мережі |

## 9. Вхід і ролі

```mermaid
sequenceDiagram
    actor E as 👤 Співробітник
    participant App as 📱 Застосунок
    participant Auth as Supabase Auth
    participant DB as Supabase
    actor Adm as 🏪 Адмін
    E->>App: ім'я, телефон, пароль, магазин
    App->>Auth: signup(380…@tel.chudoostriv.app, пароль)
    App->>DB: users {approved: false}
    Adm->>DB: approved = true (адмінка /stock/ або застосунок)
    E->>App: вхід за телефоном і паролем
    App->>Auth: token?grant_type=password
    Auth-->>App: сесія Supabase
    App->>DB: дані свого магазину й міста
```

Якщо акаунт ще лише у Firebase, вхід у Supabase не вдається: клієнт викликає `auth-migrate`,
Firebase перевіряє пароль, створюється користувач Supabase, вхід повторюється.

- **Логін.** Пароль зберігається в парі з email, тому логін — службова адреса з номера:
  `+380961234567` → `380961234567@tel.chudoostriv.app`. Користувач її не бачить, SMS не потрібні.
- **Ролі:** співробітник → адмін магазину (`admin`) → адмін мережі (`super_admin`); окремо — адмін
  залишків (`stock_admin`) і керівництво (`leadership`). Власник мережі призначає адмінів мережі
  на `/stock/`; адмін мережі — адміна залишків. Клієнт сам собі ці прапорці не ставить.
- **«Працювати як у магазині ЧО NN»** — адмін мережі тимчасово бачить застосунок очима будь-якого магазину.
- **Адмінка `/stock/` і звіт `/team/`** — окремі сесії в браузері (`TEAM_STORAGE_KEY`). Вихід зі звіту
  не закриває адмінку.

## 10. Залишки мережі

```mermaid
flowchart LR
    c["1С: «Ведомость по партиям<br/>товаров на складах»"] -->|.xlsx| app["💻 /stock/ або телефон<br/>адмін залишків"]
    app --> parse["Потоковий розбір<br/>склади «ЧО NN» у колонках"]
    parse --> rpc["stock_upload_begin / chunk / commit"]
    rpc --> stock[("таблиця stock<br/>q: магазин → кількість")]
    stock --> card["Картка товару:<br/>свій магазин + місто"]

    classDef brand fill:#FF7500,stroke:#C25500,color:#fff;
    classDef soft fill:#FFF3E8,stroke:#FF7500,color:#5A2A00;
    class app brand;
    class stock,meta soft;
```

- **Формат звіту:** у колонці B — «назва, КОД, артикул» (ділиться з кінця, бо в назвах бувають коми);
  під кожним складом — «Штрих код | Конечный остаток»; порожньо = товару немає. 1С пише
  `xl/SharedStrings.xml` з великої S — частини архіву порівнюються без урахування регістру.
- **Обсяг:** ~24 000 товарів × 46 магазинів; аркуш ~100 МБ XML читається потоково.
- **Зберігання:** рядок на товар у `stock` з мапою `q` — ключ код магазину. Скан — одне читання.
- **Захист:** магазин без товарів у файлі не обнуляється; товарів < 50% від минулого — підтвердження;
  невідомий склад — «Який це магазин?» з підказкою за назвою ТЦ.
- **Хто завантажує:** лише `stock_admin` / `super_admin`. Продавці й адмін магазину залишки тільки читають.
  Права перевіряє RLS.
- **Офлайн:** Android тримає копію свого магазину (`stock_offline_page`); копія живе кілька днів і тихо оновлюється.
- **Supabase:** `stock_upload_begin` → `stock_upload_chunk` (пачки по 2 000) → `stock_upload_commit(id, shops, confirm)` —
  одна транзакція на сервері: `q` змінюється лише для магазинів із файлу, у яких є товари; товару немає у файлі — його
  кількість для цих магазинів 0 (порожній `q` — рядок видаляється); < 50% від наявних — `confirm_required` (той самий
  сеанс, повтор лише commit); невідомий склад — `unknown_stores`. Ліміту записів немає; 24 000 × 46 — ~11 с на сервері.
  Знімок на телефоні не потрібен. Вигрузка 1С — `scripts/upload-stock-csv.js` (`Склад;Штрихкод;Артикул;Залишок`,
  серверний ключ; назви не чіпає).
- **З ПК — жива адмінка [`/stock/`](https://nikifor3663636.github.io/chudoskan/stock/)** (`web-stock/`): вхід тим самим
  номером і паролем, перетягнути .xlsx → розбір у браузері → ті самі RPC, що з телефона.
  Розбір — копія Kotlin-коду 1:1 (`web-stock/test` — ті самі випадки, що `NetworkStockTest`).
- **Довідник номенклатури 1С** (`public.nomenclature`, міграція `20261201120000_nomenclature`): усі товари мережі,
  зокрема без залишку на жодному складі (у звіт залишків вони не потрапляють). Код 1С → артикул, назви, «на сайті»,
  штрихкоди (`barcodes`, поки файл 1С їх не містить — порожньо; файл без колонки «Штрихкод» їх не стирає).
  Завантажує адмін залишків на `/stock/` → «Номенклатура» (`nomenclature_upload_begin / chunk / commit`, менше 50% —
  з підтвердженням). У «Залишках» (Android, iPhone/веб): у залишках мережі не знайшли → довідник за кодом, штрихкодом
  чи артикулом → «Є в 1С, але зараз немає на жодному складі» і «Шукати на сайті».

## 11. Адмінка `/stock/` і звіт `/team/`

Обидві сторінки збирає `pages.yml` з `web-stock/` і публікує на GitHub Pages.

| | [`/stock/`](https://nikifor3663636.github.io/chudoskan/stock/) | [`/team/`](https://nikifor3663636.github.io/chudoskan/team/) |
|---|---|---|
| Хто | адмін мережі, магазину, залишків; посада з правом блокувати персонал | адмін мережі й `leadership` — уся мережа; керуючий і заступник із журналом свого магазину — свій магазин |
| Вхід | Supabase Auth, сесія адмінки | той самий номер і пароль, **окрема** сесія `chudo-team-auth` |
| Вихід | з адмінки | лише з цієї сторінки в цьому браузері |
| Дані | таблиці й RPC адмінки | `team_access`, `team_report`, `team_log` |

Адмінка: огляд, товари, імпорт залишків / новинок / акцій, магазини, співробітники, запити пароля,
принтери, комп'ютери, стрічка дій, онлайн і прив'язка, доступ пристроїв, події безпеки, журнал,
ціни магазину, номенклатура, історія залишків, повідомлення співробітникам, налаштування мережі.
Продавець у застосунку адмінку мережі не відкриває.

Звіт показує співробітників за період: візити, IP, пристрої, дії, картку людини й експорт в Excel.
Відкриття звіту пише перегляд на сервері (`note_team_view`).

## 12. Друк

Продавець нічого не налаштовує: «Цінник» → надруковано.

```mermaid
flowchart LR
    tag["PriceTag<br/>дані 1С + ціна магазину"] --> r["LabelRenderer<br/>один Bitmap: прев'ю = друк"]
    r -->|"40×24 · 203 dpi"| ezpl["EZPL"]
    r -->|"A4 · 300 dpi"| pcl["PCL-растр"]
    ezpl & pcl --> pick{"PrinterResolver"}
    pick -->|"кеш · реєстр · пошук ≤ 6 с"| tcp["TCP 9100 → Brother"]
    pick --> usb["USB OTG"]
    pick -->|через ПК магазину| jobs[("print_jobs")] --> pc["💻 ЧудоСкан Друк"]
    pick -.->|"обраний недоступний"| ask["Питання:<br/>друкувати на іншому?"]

    classDef brand fill:#FF7500,stroke:#C25500,color:#fff;
    classDef warn fill:#FFF3E8,stroke:#FF7500,color:#5A2A00;
    class r brand;
    class ask warn;
```

- **Реєстр** таблиця `printers` (`shop_id`, `id`): id — MAC (SNMP), тому зміна IP не створює дубль.
- **Android, режим «Автоматично»:** цінники A4 спочатку йдуть через ПК магазину, якщо він підключений.
- **Веб:** «Автоматично» друкує через «ЧудоСкан Друк»; браузер сам не шукає Brother у Wi-Fi.
- **Пошук:** NSD, TCP 9100 по `printerSubnets` і /24 Wi-Fi телефона, SNMP, вебсторінка Godex.
- **Вибір принтера** запам'ятовується окремо для етикеток і A4; якщо обраний не відповідає — питання, а не
  тиха заміна.
- **A4 альбомно:** аркуш малюється 3508×2480 і повертається на 90°; розкладка рахується від друкованої
  області Brother (поле 4,2 мм).
- **EAN-13:** тиха зона 5 модулів, модуль — ціле число точок; тест читає штрихкод зі справжнього Bitmap друку.

## 13. ЧудоСкан Друк

Програма для ПК магазину. Друкує етикетки 40×24 і цінники A4 через підключені черги Windows
(USB, мережа або спільний принтер). Без служби Windows, без прав адміністратора і
без ключів сервісного акаунта.

```mermaid
sequenceDiagram
    participant PC as 💻 ЧудоСкан Друк
    participant Auth as Supabase Auth
    participant DB as Supabase
    actor Adm as 🏪 Адмін магазину
    PC->>Auth: auth-migrate → логін ПК
    PC->>DB: device_pairing (код)
    Note over PC: великий код у вікні
    Adm->>DB: код у застосунку → device_pair
    DB-->>PC: devices рядок з'явився → робочий режим
    loop пульс
        PC->>DB: agents: онлайн, принтер, черга
    end
    DB-->>PC: print_jobs (queued, для цього ПК)
    PC->>PC: друк через Windows → принтер
    PC->>DB: done / error
```

- **Права ПК** — лише його магазин: взяти завдання для себе, змінити їхній статус, писати свій пульс.
  «Відключити» видаляє рядок `devices` — доступ закривається одразу.
- **Вхід ПК:** новий комп'ютер отримує логін через `auth-migrate` (`pc: "new"`). Старий ПК з анонімною
  сесією Firebase один раз обмінює її на постійний логін; uid і підключення не змінюються.
- **Supabase:** пульс — upsert `agents` (час ставить сервер); черга — Realtime на `print_jobs` свого ПК
  + резервне опитування кожні 15 с; взяття —
  `UPDATE … SET status='printing' WHERE id=? AND status='queued' RETURNING`; завислі й старі завдання прибирає
  `pg_cron` (`app.print_jobs_maintain`, щохвилини). Код — `IAgentStore` (`FirestoreAgentStore` лишається для відкату).
- **Вікно:** 🟢 Працює · 🔵 Підключіть комп'ютер · 🔴 Потрібна увага · ⚪ Немає зв'язку; значок біля годинника.
- **Збірка:** `printer.yml` — .NET-тести → установники x64 і x86, плюс збірки для Windows 7 / 8.1.

## 14. Збірка і CI

```mermaid
flowchart LR
    push(["git push"]) --> a["android.yml"] --> a1["Rust: fmt · clippy · test"] --> a2["lint · unit-тести · APK"]
    push --> s["supabase.yml"] --> s1["міграції · pgTAP"]
    push --> r["rules.yml"] --> r1["емулятор Firestore · закриті правила"]
    push --> g["security.yml"] --> g1["шлюз пристроїв"]
    push --> p["printer.yml"] --> p1["dotnet test"] --> p2["установники x64 / x86<br/>перевірка на ключі"]
    push --> i["ios.yml"] --> i1["Rust для iOS → фреймворк → xcodebuild"]
    push --> w["pages.yml"] --> w1["GitHub Pages: / · /app/ · /stock/ · /team/"]
    a2 -.->|"тег vX.Y"| rel1["реліз APK"]
    p2 -.->|"тег printer-vX.Y.Z"| rel2["реліз установників"]
```

Версії залежностей — в одному каталозі [`gradle/libs.versions.toml`](gradle/libs.versions.toml).
Lint Android суворий: попередження — це помилки.
`pages.yml` за замовчуванням пише `CHUDO_BACKEND=supabase`. Cloudflare Pages для вебу продавця
викладається лише коли є секрети Cloudflare; адмінка й звіт живуть на GitHub Pages.

## 15. Тести

| Набір | Де | Що перевіряє |
|---|---|---|
| Ядро | `core/src/**`, `core/tests/real_responses.rs` | Штрихкоди, URL, розбір GraphQL, блокування; справжні відповіді сайту |
| Контракт моделей | `shared/src/androidUnitTest/CoreContractTest.kt` | Kotlin-моделі iPhone-мосту ↔ JSON ядра |
| Залишки мережі | `app/src/test/.../data/Network*Test.kt`, `StoreMatcherTest.kt` | Розбір звіту 1С, різниця, захист, підказка магазину |
| Друк | `app/src/test/.../print/*Test.kt` | EAN-13 (ZXing), EZPL/PCL, розкладка аркушів, вибір принтера без тихої заміни |
| Дизайн | `app/src/test/.../design/DesignSnapshots.kt` | Знімки Paparazzi екранів і цінників |
| Права Supabase | `supabase/tests` | RLS, ролі, свій магазин, `/team/`, відмови |
| Адмінка й звіт | `web-stock/test` | Розбір 1С, вхід, окрема сесія `/team/`, розкладка звіту |
| Правила Firestore | `rules-tests/rules.test.js` | Закриті правила: читання й запис заборонені |
| Шлюз | `security/` | Прив'язка телефону |
| ЧудоСкан Друк | `printer/ChudoScan.Print.Tests` | Принтер, дедуплікація, код, завислі завдання, стан |

Якщо сайт змінить розмітку, першими впадуть тести на `fixtures` — раніше, ніж це помітять продавці.

## 16. Рішення

| Рішення | Чому |
|---|---|
| **Rust для спільної логіки** | Ядро з'явилося раніше iPhone-версії й покрите тестами на справжніх відповідях; маленька нативна бібліотека для всіх платформ |
| **Ядро без мережі** | HTTP потребує платформного (cookies, WebView для Cloudflare); так ядро детерміноване |
| **Два мости** | UniFFI зручніший для Android, але не підтримує Kotlin/Native; для iPhone — C + JSON + контрактний тест |
| **Supabase Auth і REST на iPhone і в вебі** | Той самий вхід, що в застосунку; Firebase лишається лише для перенесення старих акаунтів |
| **Вхід за телефоном без SMS** | SMS платні; телефон + пароль безкоштовні, а підтвердження адміном закриває доступ стороннім |
| **ПК отримує логін і підключається кодом** | Жодних ключів сервісного акаунта на комп'ютерах магазинів; права лише свого магазину |
| **Адмінка `/stock/` і звіт `/team/` окремо** | Керівництву не потрібна адмінка; окрема сесія, щоб вихід зі звіту не вибивав адміна |
| **Firestore закритий, не видалений одразу** | Відкат можливий лише разом зі старими правилами; живі дані вже в Supabase |
| **Залишки мережі одним звітом 1С** | Один файл від адміна мережі замість вивантаження в кожному магазині; застосування — транзакція на сервері |
| **Ручний DI** | Один контейнер на десяток залежностей зрозуміліший за Hilt/Koin і не сповільнює збірку |

## 17. Обмеження

- Сайт віддає наявність «є / немає»; кількість — лише зі звіту 1С і на момент завантаження.
- Без інтернету Android читає офлайн-копію свого магазину; iPhone і веб залежать від мережі сильніше.
- Firestore закритий: стара збірка з `BACKEND=firestore` живих даних не побачить, доки не повернуть старі правила.
- UPCitemdb (безкоштовно) — близько 100 запитів на добу; прив'язані штрихкоди ліміт не витрачають.
- iPhone у TestFlight потребує Apple Developer Program; CI до цього готовий. Живий iPhone — Safari і GitHub Pages `/app/`.
- Замовлення поки на демо-даних.
- Шлюз пристроїв на Render Free засинає; `gateway-keepalive.yml` будить його в робочі години.
