package ua.chudo.scanner.print

import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** Откуда [PrinterResolver] берёт принтеры. В приложении — реестр, сеть, USB и ПК-агент; в тестах — подделки. */
interface PrinterSource {
    suspend fun preferred(kind: LabelKind): String = "auto"
    suspend fun clearPreferred(kind: LabelKind) {}
    suspend fun candidates(kind: LabelKind): List<PrinterRecord> =
        (registry() + listOfNotNull(usb(kind), agent(kind))).filter { it.kind == kind }.distinctBy { it.id }
    /** Принтеры магазина из общего реестра (снимок слушателя). */
    fun registry(): List<PrinterRecord>

    /** Отвечает ли принтер (для сети — TCP-соединение за 1 с). */
    suspend fun alive(r: PrinterRecord): Boolean

    /** Принтер вида, подключённый кабелем к этому телефону. */
    suspend fun usb(kind: LabelKind): PrinterRecord?

    /** Фоновый поиск в сети до 6 с; найденный уже записан в реестр (новый IP — тот же id). */
    suspend fun discover(kind: LabelKind): PrinterRecord?

    /** Принтер этого вида на компьютере магазина, если агент на связи (lastSeen ≤ 3 мин). */
    suspend fun agent(kind: LabelKind): PrinterRecord?
}

/** Как нашли принтер — для журнала и тестов. */
enum class Via { PREFERRED, CACHE, USB, REGISTRY, DISCOVERY, AGENT }

data class Pick(
    val record: PrinterRecord,
    val via: Via,
    val confirmationRequired: Boolean = false,
    val alternative: PrinterRecord? = null,
    /** Обраного принтера немає серед доступних (USB вийняли, ПК вимкнено, адмін видалив): [record] — заглушка. */
    val missing: Boolean = false,
)

/** Заглушка для обраного принтера, якого зараз немає серед доступних: друкувати на неї не можна. */
fun missingPreferred(id: String, kind: LabelKind) =
    PrinterRecord(id = id, model = "", name = PrinterResolver.MISSING_NAME, kind = kind)

/** Вибір із реєстру магазину — не USB цього телефону і не принтер ПК-агента (ті можуть повернутися). */
fun isRegistryId(id: String) = !id.startsWith("usb-") && !id.startsWith("m-agent-")

/**
 * Автовыбор принтера по виду (этикетка 40×24 → `label_40x24`, ценники и A4 → `a4`), без участия сотрудника:
 * 0. выбран конкретный принтер: отвечает → он; не отвечает или его нет → вопрос сотруднику
 *    ([Pick.confirmationRequired]) с альтернативой — молча на другом не печатаем;
 * 1. принтер, выбранный в этой сессии, отвечает → он;
 * 2. принтер вида на USB этого телефона;
 * 2а. A4: ПК-агент на связи и у него есть A4-очередь → печать через компьютер (там принтер,
 *     который магазин сам добавил в Windows). Сеть ТРЦ общая: первым ответивший сетевой A4
 *     часто чужой, и лист выходит в другом магазине;
 * 3. из реестра магазина — тот, кто первым ответил на isAlive();
 * 4. никто не ответил → фоновый поиск до 6 с (новый IP пишется в реестр);
 * 5. в сети не нашли, но ПК-агент на связи → печать через компьютер (етикетки);
 * 6. ничего → `null`: одно сообщение «Принтер … не знайдено» и «Спробувати ще».
 */
class PrinterResolver(private val src: PrinterSource) {
    /** Кеш на сессию: вид → id принтера. */
    private val cache = mutableMapOf<LabelKind, String>()

    suspend fun resolve(kind: LabelKind): Pick? {
        val preferred = src.preferred(kind)
        if (preferred != "auto") {
            val candidates = src.candidates(kind)
            val selected = candidates.firstOrNull { it.id == preferred }
            if (selected != null) {
                if (alive(selected)) return remember(kind, Pick(selected, Via.PREFERRED))
                return Pick(selected, Via.PREFERRED, confirmationRequired = true,
                    alternative = firstAlive(candidates.filter { it.id != preferred }))
            }
            // Обраного немає. Вибір скидаємо лише для запису реєстру, який видалив адмін, —
            // тоді питання буде один раз, а далі авто. USB і ПК можуть повернутися: вибір лишаємо.
            if (isRegistryId(preferred)) src.clearPreferred(kind)
            forget(kind)
            return Pick(missingPreferred(preferred, kind), Via.PREFERRED, confirmationRequired = true,
                alternative = firstAlive(candidates), missing = true)
        }
        val network = src.registry().filter { it.kind == kind && it.transport == Link.TCP && it.ip.isNotEmpty() }
        val cached = cache[kind]?.let { id -> network.firstOrNull { it.id == id } }
        if (kind == LabelKind.PLAIN) {
            src.usb(kind)?.let { return remember(kind, Pick(it, Via.USB)) }
            src.agent(kind)?.let { return remember(kind, Pick(it, Via.AGENT)) }
        }
        if (cached != null && alive(cached)) return remember(kind, Pick(cached, Via.CACHE))
        if (kind != LabelKind.PLAIN) src.usb(kind)?.let { return remember(kind, Pick(it, Via.USB)) }
        firstAlive(network.filter { it.id != cached?.id })?.let { return remember(kind, Pick(it, Via.REGISTRY)) }
        src.discover(kind)?.let { return remember(kind, Pick(it, Via.DISCOVERY)) }
        if (kind != LabelKind.PLAIN) src.agent(kind)?.let { return remember(kind, Pick(it, Via.AGENT)) }
        cache.remove(kind)
        return null
    }

    /** Печать на выбранный принтер не прошла — в следующий раз ищем заново. */
    fun forget(kind: LabelKind) {
        cache.remove(kind)
    }

    /** Текущий выбор сессии (бейдж «Основний для …» у администратора). */
    fun chosen(kind: LabelKind): String? = cache[kind]

    companion object {
        const val MISSING_NAME = "Обраний принтер"
    }

    private fun remember(kind: LabelKind, p: Pick): Pick {
        cache[kind] = p.record.id
        return p
    }

    /** Все проверяются параллельно; берём первого ответившего. */
    private suspend fun firstAlive(list: List<PrinterRecord>): PrinterRecord? {
        if (list.isEmpty()) return null
        return channelFlow { list.forEach { r -> launch { if (alive(r)) send(r) } } }.firstOrNull()
    }

    private suspend fun alive(r: PrinterRecord): Boolean = try {
        withTimeoutOrNull(1_000) { src.alive(r) } == true
    } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
}
