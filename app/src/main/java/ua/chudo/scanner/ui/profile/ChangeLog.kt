package ua.chudo.scanner.ui.profile

/** Мітка рядка в історії змін, як у прототипі: «Нове · …», «Покращено · …», «Друк · …». */
internal enum class ChangeTag(val label: String) { NEW("Нове"), BETTER("Покращено"), PRINT("Друк") }

internal class Release(val version: String, val items: List<Pair<ChangeTag, String>>)

/** Історія змін — від нової до старої. Нова версія — додати зверху. */
internal val RELEASES = listOf(
    Release(
        "3.3.97",
        listOf(
            ChangeTag.BETTER to "Оновлення не зависає: завантаження не зупиняється, коли застосунок згорнули, і докачується після обриву.",
            ChangeTag.BETTER to "Нова версія приходить швидше — перевірка кожні 2 хвилини.",
        ),
    ),
    Release(
        "3.3.96",
        listOf(
            ChangeTag.PRINT to "«Принтери»: стан «онлайн» у кожному рядку, кнопка «Підключити комп’ютер».",
            ChangeTag.NEW to "«Історія змін» — стрічка версій.",
            ChangeTag.PRINT to "Код підключення ПК — шість клітинок і велика цифрова панель.",
        ),
    ),
    Release(
        "3.3.95",
        listOf(
            ChangeTag.NEW to "Новинки — великі плитки по дві в ряд.",
            ChangeTag.BETTER to "«Залишки» відкриваються одразу, без вкладок.",
            ChangeTag.BETTER to "Швидші переходи між екранами.",
        ),
    ),
    Release(
        "3.3.94",
        listOf(
            ChangeTag.NEW to "Замовлення — окремі картки з фото, сумою й кнопкою.",
            ChangeTag.BETTER to "Збирання: оплата вгорі, прогрес у картці, підказка під списком.",
            ChangeTag.PRINT to "Розміри у вікні друку: «Етикетка · Цінник · Великий».",
            ChangeTag.NEW to "Сума для термінала, історія сканів і кнопка «Відкрити кошик» у сповіщенні.",
        ),
    ),
    Release(
        "3.3.92",
        listOf(
            ChangeTag.NEW to "Новий сканер: режими, ціна й наявність одразу після скану.",
            ChangeTag.BETTER to "Картка товару: коди копіюються одним дотиком.",
            ChangeTag.BETTER to "Кошик: кількість великими кнопками, видалення — значком кошика.",
        ),
    ),
    Release(
        "Раніше",
        listOf(
            ChangeTag.BETTER to "Сканер читає дрібні й далекі штрихкоди, у темряві й на коробках.",
            ChangeTag.NEW to "Пошук за кодом BOC і штрихкодом — знайдеться кожен товар магазину.",
            ChangeTag.NEW to "Посада в анкеті під час реєстрації.",
            ChangeTag.PRINT to "Друк через принтери Windows: «ЧудоСкан Друк» на ПК магазину.",
        ),
    ),
)

/** Підпис біля версії: «поточна» для встановленої. */
internal fun releaseNote(version: String, current: String): String? = if (version == current) "поточна" else null
