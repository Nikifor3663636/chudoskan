package ua.chudo.shared.ui

import ua.chudo.shared.data.ActivityKind
import ua.chudo.shared.data.TrailEntry

/** Відкритий екран → дія для стрічки в адмінці: пошук, товар, залишок, каталог або просто екран. */
fun trailFor(screen: Screen): TrailEntry = when (screen) {
    is Screen.Results -> TrailEntry("search", mapOf("query" to screen.query))
    is Screen.Product -> TrailEntry("product", mapOf("code" to (screen.barcode ?: screen.urlKey), "screen" to "Картка товару"))
    is Screen.ScanResult -> TrailEntry("product", mapOf("code" to screen.code, "screen" to "Після скану"))
    is Screen.StockItem -> TrailEntry("stock", mapOf("code" to screen.barcode))
    is Screen.CatalogProducts -> TrailEntry("catalog", mapOf("category" to screen.title))
    is Screen.Highlights -> TrailEntry("screen", mapOf("screen" to if (screen.kind == "promo") "Акції" else "Новинки"))
    else -> TrailEntry("screen", mapOf("screen" to screenTitle(screen)))
}

/** Назва екрана для адміна. */
fun screenTitle(screen: Screen): String = when (screen) {
    Screen.Home -> "Головна"
    Screen.Scan -> "Сканер"
    Screen.Stock -> "Залишки"
    Screen.MyShop -> "Мій магазин"
    Screen.Cart -> "Кошик"
    Screen.ScanCart -> "Сканер у кошик"
    Screen.Orders -> "Замовлення"
    Screen.ScannerSettings -> "Налаштування сканера"
    Screen.History -> "Історія"
    Screen.Team -> "Колектив"
    Screen.Printers -> "Принтери"
    Screen.Notifications -> "Сповіщення"
    Screen.ScanOrder -> "Сканер замовлення"
    Screen.ScanStock -> "Сканер залишків"
    Screen.ScanPrice -> "Сканер цінників"
    Screen.Labels -> "Друк цінників"
    Screen.ScanRecount -> "Сканер перерахунку"
    Screen.Recount -> "Перерахунок"
    Screen.Catalog -> "Каталог"
    Screen.Profile -> "Профіль"
    Screen.Recent -> "Нещодавні"
    Screen.DeviceKey -> "Прив'язка телефону"
    else -> screen::class.simpleName ?: "Екран"
}

/** Записи «Операцій» на телефоні, що йдуть і в стрічку адмінки. Залишки й принтери — системні, не дії людини. */
fun trailFor(kind: ActivityKind, title: String, detail: String): TrailEntry? = when (kind) {
    ActivityKind.SCAN -> TrailEntry("scan", mapOf("code" to detail, "mode" to "Товар"))
    ActivityKind.PRINT -> TrailEntry("tag_print", mapOf("name" to detail))
    ActivityKind.CART -> TrailEntry("order", mapOf("name" to title, "sum" to detail))
    ActivityKind.ORDER -> TrailEntry("order", mapOf("name" to title, "order" to detail))
    ActivityKind.STOCK, ActivityKind.PRINTER -> null
}
