//! Звіт 1С «Ведомость по партиям товаров на складах» (.xlsx, аркуш буває ~100 МБ XML) — залишки всієї мережі.
//! Той самий розбір, що був на Kotlin (NetworkStockParser) і в адмінці, але потоком у Rust:
//! у рази швидше й майже без пам'яті — аркуш не читається цілком, рядки обробляються одразу.
//!
//! Будова звіту:
//! - над шапкою — заголовок звіту;
//! - шапка: колонка «Номенклатура, Код, Артикул», далі через одну — склади «ЧО NN Місто (ТЦ …)»;
//! - під кожним складом: «Штрих код | Конечный остаток», нижче «Количество»;
//! - далі рядок на товар; рядки «Итого» пропускаємо.
//!
//! Шапку й склади шукаємо за текстом, а не за номерами рядків.

use std::collections::HashMap;
use std::io::{BufRead, BufReader, Read, Seek, SeekFrom};

use quick_xml::events::{BytesRef, Event};
use quick_xml::Reader;

use crate::error::CoreError;

/// Склад зі звіту 1С: «ЧО 22 Київ (ТЦ …)» → code "22", city «Київ».
#[derive(Debug, Clone, PartialEq, uniffi::Record, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ReportStore {
    pub code: String,
    pub name: String,
    pub city: String,
}

/// Товар мережі: кількість за кодом магазину (лише ненульові).
#[derive(Debug, Clone, PartialEq, uniffi::Record, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ReportItem {
    pub barcode: String,
    pub name: String,
    pub code: String,
    pub article: String,
    /// Кількість у кожному складі в порядку [StockReport::stores]; 0 — немає.
    /// Масив чисел, а не словник «код → кількість»: передати в Kotlin у рази дешевше.
    pub qty: Vec<f64>,
}

impl ReportItem {
    /// Кількість у складі з кодом [code] (0 — немає).
    pub fn qty_in(&self, stores: &[ReportStore], code: &str) -> f64 {
        stores.iter().position(|s| s.code == code).map_or(0.0, |i| self.qty[i])
    }
}

#[derive(Debug, Clone, PartialEq, uniffi::Record, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct StockReport {
    pub stores: Vec<ReportStore>,
    /// У порядку першої появи штрихкоду у звіті.
    pub items: Vec<ReportItem>,
    /// Рядки товарів без штрихкоду (пропущені).
    pub no_barcode: u32,
}

/// Розбір звіту з файлу (Android: файл, скопійований у кеш застосунку).
#[uniffi::export]
pub fn parse_stock_report_file(path: String) -> Result<StockReport, CoreError> {
    let file = std::fs::File::open(&path).map_err(|_| stock_error("Не вдалося відкрити файл."))?;
    parse_stock_report(BufReader::with_capacity(1 << 16, file))
}

/// Розбір звіту з байтів (веб: файл, вибраний у браузері).
pub fn parse_stock_report_bytes(bytes: &[u8]) -> Result<StockReport, CoreError> {
    parse_stock_report(std::io::Cursor::new(bytes))
}

fn stock_error(msg: &str) -> CoreError {
    CoreError::Stock { msg: msg.to_string() }
}

pub fn parse_stock_report<R: Read + Seek + Send>(input: R) -> Result<StockReport, CoreError> {
    let mut zip = Zip::open(input)
        .ok_or_else(|| stock_error("Це не файл Excel .xlsx. Збережіть звіт 1С як «Книга Excel (.xlsx)»."))?;
    // Частини zip — без урахування регістру: 1С пише `xl/SharedStrings.xml`. Перший аркуш — з найменшим номером.
    let mut shared = None;
    let mut sheet: Option<(u32, usize)> = None;
    for (i, entry) in zip.entries.iter().enumerate() {
        let lower = entry.name.to_lowercase();
        if lower == "xl/sharedstrings.xml" {
            shared = Some(i);
        } else if let Some(rest) =
            lower.strip_prefix("xl/worksheets/sheet").and_then(|r| r.strip_suffix(".xml"))
        {
            let n = rest.parse().unwrap_or(999);
            if sheet.is_none_or(|(best, _)| n < best) {
                sheet = Some((n, i));
            }
        }
    }
    let strings = match shared {
        Some(i) => read_shared_strings(BufReader::new(zip.read(i)?))?,
        None => Vec::new(),
    };
    let (_, sheet) = sheet.ok_or_else(|| stock_error("У файлі Excel немає аркушів."))?;
    // Швидкий сканер для звичайного аркуша (так пише 1С і Excel); незвичний XML — повільніший quick-xml.
    let mut report = ReportBuilder::default();
    if prefetched(zip.read(sheet)?, |input| scan_sheet(input, &strings, |row| report.row(row)))? {
        return report.finish();
    }
    let mut report = ReportBuilder::default();
    read_sheet(BufReader::with_capacity(1 << 16, zip.read(sheet)?), &strings, |row| report.row(row))?;
    report.finish()
}

// ---------- Zip ----------
// Свій мінімальний читач zip (оглавлення + deflate): бібліотека `zip` тягне getrandom з прив'язками
// до JavaScript, і тоді ядро в браузері не завантажується без них.

struct ZipEntry {
    name: String,
    method: u16,
    compressed: u64,
    offset: u64,
}

struct Zip<R> {
    input: R,
    entries: Vec<ZipEntry>,
}

fn u16_at(b: &[u8], i: usize) -> u16 {
    u16::from_le_bytes([b[i], b[i + 1]])
}

fn u32_at(b: &[u8], i: usize) -> u32 {
    u32::from_le_bytes([b[i], b[i + 1], b[i + 2], b[i + 3]])
}

impl<R: Read + Seek + Send> Zip<R> {
    /// Оглавлення (central directory) з кінця файлу. Не zip — `None`.
    fn open(mut input: R) -> Option<Self> {
        let len = input.seek(SeekFrom::End(0)).ok()?;
        let tail_len = len.min(22 + 65_535);
        input.seek(SeekFrom::Start(len - tail_len)).ok()?;
        let mut tail = vec![0u8; tail_len as usize];
        input.read_exact(&mut tail).ok()?;
        let eocd = (0..tail.len().saturating_sub(21)).rev().find(|&i| u32_at(&tail, i) == 0x0605_4b50)?;
        let count = u16_at(&tail, eocd + 10) as usize;
        let size = u32_at(&tail, eocd + 12) as u64;
        let start = u32_at(&tail, eocd + 16) as u64;
        input.seek(SeekFrom::Start(start)).ok()?;
        let mut dir = vec![0u8; size as usize];
        input.read_exact(&mut dir).ok()?;
        let mut entries = Vec::with_capacity(count);
        let mut i = 0;
        while entries.len() < count && i + 46 <= dir.len() && u32_at(&dir, i) == 0x0201_4b50 {
            let (name_len, extra, comment) =
                (u16_at(&dir, i + 28) as usize, u16_at(&dir, i + 30) as usize, u16_at(&dir, i + 32) as usize);
            let name = String::from_utf8_lossy(dir.get(i + 46..i + 46 + name_len)?).into_owned();
            entries.push(ZipEntry {
                name,
                method: u16_at(&dir, i + 10),
                compressed: u32_at(&dir, i + 20) as u64,
                offset: u32_at(&dir, i + 42) as u64,
            });
            i += 46 + name_len + extra + comment;
        }
        (!entries.is_empty()).then_some(Zip { input, entries })
    }

    /// Вміст частини потоком: без розпакування всього аркуша в пам'ять.
    fn read(&mut self, i: usize) -> Result<Box<dyn Read + Send + '_>, CoreError> {
        let broken = || stock_error("Файл Excel пошкоджено.");
        let e = &self.entries[i];
        let (method, compressed) = (e.method, e.compressed);
        self.input.seek(SeekFrom::Start(e.offset)).map_err(|_| broken())?;
        let mut head = [0u8; 30];
        self.input.read_exact(&mut head).map_err(|_| broken())?;
        if u32_at(&head, 0) != 0x0403_4b50 {
            return Err(broken());
        }
        let skip = u16_at(&head, 26) as i64 + u16_at(&head, 28) as i64;
        self.input.seek(SeekFrom::Current(skip)).map_err(|_| broken())?;
        let data = (&mut self.input).take(compressed);
        match method {
            0 => Ok(Box::new(data)),
            8 => Ok(Box::new(flate2::read::DeflateDecoder::new(BufReader::with_capacity(1 << 16, data)))),
            _ => Err(stock_error(
                "Файл Excel стиснуто невідомим способом. Збережіть звіт 1С як «Книга Excel (.xlsx)».",
            )),
        }
    }
}

// ---------- XML ----------

fn xml_error(_: impl std::fmt::Display) -> CoreError {
    stock_error("Файл Excel пошкоджено: не вдалося прочитати аркуш.")
}

/// Текст посилання `&amp;`, `&#1234;`.
fn reference(r: &BytesRef) -> String {
    if let Ok(Some(c)) = r.resolve_char_ref() {
        return c.to_string();
    }
    match r.xml10_content().as_ref() {
        "amp" => "&",
        "lt" => "<",
        "gt" => ">",
        "quot" => "\"",
        "apos" => "'",
        _ => "",
    }
    .to_string()
}

fn reader<R: BufRead>(input: R) -> Reader<R> {
    let mut r = Reader::from_reader(input);
    r.config_mut().trim_text(false);
    r
}

fn read_shared_strings<R: BufRead>(input: R) -> Result<Vec<String>, CoreError> {
    let mut xml = reader(input);
    let mut buf = Vec::new();
    let mut out = Vec::new();
    let mut text = String::new();
    let (mut in_t, mut in_rph) = (false, false); // фонетичні підказки — не текст клітинки
    loop {
        match xml.read_event_into(&mut buf).map_err(xml_error)? {
            Event::Start(e) => match e.local_name().as_ref() {
                "si" => text.clear(),
                "t" => in_t = true,
                "rPh" => in_rph = true,
                _ => {}
            },
            Event::Empty(e) if e.local_name().as_ref() == "si" => out.push(String::new()),
            Event::Text(t) if in_t && !in_rph => text.push_str(&t.xml10_content()),
            Event::CData(t) if in_t && !in_rph => text.push_str(&t.xml10_content()),
            Event::GeneralRef(r) if in_t && !in_rph => text.push_str(&reference(&r)),
            Event::End(e) => match e.local_name().as_ref() {
                "si" => out.push(std::mem::take(&mut text)),
                "t" => in_t = false,
                "rPh" => in_rph = false,
                _ => {}
            },
            Event::Eof => break,
            _ => {}
        }
        buf.clear();
    }
    Ok(out)
}

/// "AB12" → 27.
pub fn column_index(cell_ref: &[u8]) -> usize {
    let mut n = 0usize;
    for &b in cell_ref {
        if !b.is_ascii_alphabetic() {
            break;
        }
        n = n * 26 + (b.to_ascii_uppercase() - b'A' + 1) as usize;
    }
    n.saturating_sub(1)
}

/// Адреса клітинки («B7») і чи це спільний рядок (t="s") — без виділення пам'яті.
fn cell_attrs(e: &quick_xml::events::BytesStart) -> (Option<usize>, bool) {
    let (mut col, mut shared) = (None, false);
    for a in e.attributes().flatten() {
        match a.key.local_name().as_ref() {
            "r" => col = Some(column_index(a.value.as_bytes())),
            "t" => shared = a.value.as_ref() == "s",
            _ => {}
        }
    }
    (col, shared)
}

/// Клітинка рядка: спільний рядок (номер) або текст у буфері рядка (початок, кінець).
#[derive(Clone, Copy)]
enum CellText {
    Empty,
    Shared(usize),
    Inline(usize, usize),
}

/// Рядки аркуша: клітинки з порожніми рядками на місці пропусків (як в Excel).
/// Без виділення пам'яті на клітинку: спільні рядки — посиланням, числа й текст — в одному буфері рядка.
fn read_sheet<R: BufRead>(
    input: R,
    strings: &[String],
    mut on_row: impl FnMut(&[&str]),
) -> Result<(), CoreError> {
    let mut xml = reader(input);
    let mut buf = Vec::new();
    let mut in_row = false;
    let mut cells: Vec<CellText> = Vec::new();
    let mut text = String::new(); // тексти клітинок рядка підряд
    let mut col = 0usize;
    let mut shared = false;
    let mut start = 0usize;
    let mut in_value = false;
    loop {
        match xml.read_event_into(&mut buf).map_err(xml_error)? {
            Event::Start(e) => match e.local_name().as_ref() {
                "row" => {
                    in_row = true;
                    cells.clear();
                    text.clear();
                }
                "c" => {
                    let (at, is_shared) = cell_attrs(&e);
                    col = at.unwrap_or(cells.len());
                    shared = is_shared;
                    start = text.len();
                }
                "v" | "t" => in_value = true,
                _ => {}
            },
            // Порожній рядок <row/> — теж рядок (без клітинок).
            Event::Empty(e) if e.local_name().as_ref() == "row" => on_row(&[]),
            Event::Text(t) if in_value => text.push_str(&t.xml10_content()),
            Event::CData(t) if in_value => text.push_str(&t.xml10_content()),
            Event::GeneralRef(r) if in_value => text.push_str(&reference(&r)),
            Event::End(e) => match e.local_name().as_ref() {
                "v" | "t" => in_value = false,
                "c" if in_row => {
                    let cell = if shared {
                        let index = text[start..].trim().parse::<usize>().ok();
                        text.truncate(start);
                        index.filter(|&i| i < strings.len()).map_or(CellText::Empty, CellText::Shared)
                    } else {
                        CellText::Inline(start, text.len())
                    };
                    if cells.len() <= col {
                        cells.resize(col + 1, CellText::Empty);
                    }
                    cells[col] = cell;
                }
                "row" if in_row => {
                    in_row = false;
                    // Перегляд рядка: &str на спільні рядки й на буфер (один невеликий список на рядок).
                    let v: Vec<&str> = cells
                        .iter()
                        .map(|c| match *c {
                            CellText::Empty => "",
                            CellText::Shared(i) => strings[i].as_str(),
                            CellText::Inline(a, b) => &text[a..b],
                        })
                        .collect();
                    on_row(&v);
                }
                _ => {}
            },
            Event::Eof => break,
            _ => {}
        }
        buf.clear();
    }
    Ok(())
}

// ---------- Швидкий сканер аркуша ----------
// quick-xml розбирає кожну подію загально — на 4+ млн клітинок це більша частина часу. Тут — лише те, що є
// в аркуші: <row>, <c r t>, <v>/<t> з текстом, сутності. Префікси (<x:c>) і CDATA — повертаємо `false`,
// і аркуш читає quick-xml (`read_sheet`), той самий результат.

/// Розбір аркуша потоком; `Ok(false)` — незвичний XML, `on_row` треба почати спочатку іншим читачем.
fn scan_sheet<R: Read>(
    mut input: R,
    strings: &[String],
    mut on_row: impl FnMut(&[&str]),
) -> Result<bool, CoreError> {
    let mut buf: Vec<u8> = Vec::with_capacity(1 << 20);
    let mut row = RowState::default();
    let mut eof = false;
    while !eof {
        // Дочитуємо шматок і розбираємо до останнього цілого рядка `</row>`; хвіст лишається на наступний раз.
        let have = buf.len();
        buf.resize(have + (1 << 18), 0);
        let n = read_full(&mut input, &mut buf[have..]).map_err(|_| stock_error("Файл Excel пошкоджено."))?;
        buf.truncate(have + n);
        eof = n == 0;
        let cut = if eof {
            buf.len()
        } else {
            match memchr::memmem::rfind(&buf, b"</row>") {
                Some(p) => p + 6,
                None => continue,
            }
        };
        if !scan_rows(&buf[..cut], strings, &mut row, &mut on_row)? {
            return Ok(false);
        }
        buf.drain(..cut);
    }
    Ok(true)
}

/// Розпакування в окремому потоці, поки цей потік розбирає XML (телефон і ПК; у браузері потоків немає).
#[cfg(not(target_arch = "wasm32"))]
fn prefetched<T>(mut input: impl Read + Send, f: impl FnOnce(&mut dyn Read) -> T) -> T {
    use std::sync::mpsc::{sync_channel, Receiver};

    struct Chunks {
        rx: Receiver<std::io::Result<Vec<u8>>>,
        cur: Vec<u8>,
        pos: usize,
    }
    impl Read for Chunks {
        fn read(&mut self, out: &mut [u8]) -> std::io::Result<usize> {
            if self.pos == self.cur.len() {
                match self.rx.recv() {
                    Ok(chunk) => (self.cur, self.pos) = (chunk?, 0),
                    Err(_) => return Ok(0), // кінець
                }
            }
            let n = out.len().min(self.cur.len() - self.pos);
            out[..n].copy_from_slice(&self.cur[self.pos..self.pos + n]);
            self.pos += n;
            Ok(n)
        }
    }

    std::thread::scope(|s| {
        let (tx, rx) = sync_channel(4);
        s.spawn(move || loop {
            let mut chunk = vec![0u8; 1 << 18];
            let sent = match read_full(&mut input, &mut chunk) {
                Ok(0) => break,
                Ok(n) => {
                    chunk.truncate(n);
                    tx.send(Ok(chunk))
                }
                Err(e) => tx.send(Err(e)),
            };
            // Розбір закінчився раніше (незвичний XML, помилка) — приймача вже немає.
            if sent.is_err() {
                break;
            }
        });
        // `Chunks` (приймач) зникає разом із цим замиканням — потік зупиниться, і scope його дочекається.
        f(&mut Chunks { rx, cur: Vec::new(), pos: 0 })
    })
}

#[cfg(target_arch = "wasm32")]
fn prefetched<T>(mut input: impl Read + Send, f: impl FnOnce(&mut dyn Read) -> T) -> T {
    f(&mut input)
}

fn read_full<R: Read>(input: &mut R, out: &mut [u8]) -> std::io::Result<usize> {
    let mut n = 0;
    while n < out.len() {
        match input.read(&mut out[n..]) {
            Ok(0) => break,
            Ok(k) => n += k,
            Err(e) if e.kind() == std::io::ErrorKind::Interrupted => {}
            Err(e) => return Err(e),
        }
    }
    Ok(n)
}

#[derive(Default)]
struct RowState {
    in_row: bool,
    cells: Vec<CellText>,
    text: String,
    col: usize,
    shared: bool,
    start: usize,
}

/// Ім'я тегу після `<` (без `/`), до пробілу, `>` або `/`.
fn tag_name(b: &[u8]) -> &[u8] {
    let end =
        b.iter().position(|&c| matches!(c, b' ' | b'>' | b'/' | b'\t' | b'\n' | b'\r')).unwrap_or(b.len());
    &b[..end]
}

fn scan_rows(
    b: &[u8],
    strings: &[String],
    st: &mut RowState,
    on_row: &mut impl FnMut(&[&str]),
) -> Result<bool, CoreError> {
    let broken = || stock_error("Файл Excel пошкоджено: не вдалося прочитати аркуш.");
    let mut i = 0;
    while let Some(p) = memchr::memchr(b'<', &b[i..]) {
        let lt = i + p;
        let rest = &b[lt + 1..];
        // Кінець тегу; `>` в значеннях атрибутів аркуша не буває (Excel пише &gt;).
        let Some(gt) = memchr::memchr(b'>', rest).map(|g| lt + 1 + g) else {
            return Err(broken());
        };
        let closing = rest.first() == Some(&b'/');
        let name = tag_name(if closing { &rest[1..] } else { rest });
        i = gt + 1;
        match rest.first() {
            Some(b'?') => continue,
            Some(b'!') => {
                // Коментар <!-- … --> пропускаємо; CDATA тощо — до quick-xml.
                if !rest.starts_with(b"!--") {
                    return Ok(false);
                }
                let Some(end) = memchr::memmem::find(&b[lt..], b"-->") else { return Err(broken()) };
                i = lt + end + 3;
                continue;
            }
            _ => {}
        }
        if name.contains(&b':') {
            let local = &name[name.iter().rposition(|&c| c == b':').unwrap() + 1..];
            if matches!(local, b"row" | b"c" | b"v" | b"t" | b"is" | b"sheetData") {
                return Ok(false);
            }
            continue;
        }
        let self_closing = b[gt - 1] == b'/';
        match (closing, name) {
            (false, b"row") if self_closing => on_row(&[]),
            (false, b"row") => {
                st.in_row = true;
                st.cells.clear();
                st.text.clear();
            }
            // Порожня клітинка <c r="B7" s="3"/> — як і в quick-xml-читачі, нічого не пишемо.
            (false, b"c") if !self_closing => {
                let (at, shared) = scan_cell_attrs(&b[lt + 2..gt]);
                st.col = at.unwrap_or(st.cells.len());
                st.shared = shared;
                st.start = st.text.len();
            }
            (false, b"v" | b"t") if !self_closing => {
                // Текст значення — до наступного тегу.
                let end = memchr::memchr(b'<', &b[i..]).map_or(b.len(), |e| i + e);
                let raw = std::str::from_utf8(&b[i..end]).map_err(|_| broken())?;
                if raw.contains('&') {
                    unescape_into(raw, &mut st.text);
                } else {
                    st.text.push_str(raw);
                }
                i = end;
            }
            (true, b"c") if st.in_row => {
                let cell = if st.shared {
                    let index = st.text[st.start..].trim().parse::<usize>().ok();
                    st.text.truncate(st.start);
                    index.filter(|&k| k < strings.len()).map_or(CellText::Empty, CellText::Shared)
                } else {
                    CellText::Inline(st.start, st.text.len())
                };
                if st.cells.len() <= st.col {
                    st.cells.resize(st.col + 1, CellText::Empty);
                }
                st.cells[st.col] = cell;
            }
            (true, b"row") if st.in_row => {
                st.in_row = false;
                let text = &st.text;
                let v: Vec<&str> = st
                    .cells
                    .iter()
                    .map(|c| match *c {
                        CellText::Empty => "",
                        CellText::Shared(k) => strings[k].as_str(),
                        CellText::Inline(a, z) => &text[a..z],
                    })
                    .collect();
                on_row(&v);
            }
            _ => {}
        }
    }
    Ok(true)
}

/// Атрибути `r="B7"` і `t="s"` з тексту тегу після `<c`.
fn scan_cell_attrs(mut a: &[u8]) -> (Option<usize>, bool) {
    let (mut col, mut shared) = (None, false);
    while let Some(eq) = memchr::memchr(b'=', a) {
        let key = a[..eq].trim_ascii();
        let Some(&q) = a.get(eq + 1) else { break };
        if q != b'"' && q != b'\'' {
            break;
        }
        let Some(len) = memchr::memchr(q, &a[eq + 2..]) else { break };
        let value = &a[eq + 2..eq + 2 + len];
        match key {
            b"r" => col = Some(column_index(value)),
            b"t" => shared = value == b"s",
            _ => {}
        }
        a = &a[eq + 2 + len + 1..];
    }
    (col, shared)
}

/// `&amp;`, `&#1234;`, `&#x4E2D;` → символи.
fn unescape_into(s: &str, out: &mut String) {
    let mut rest = s;
    while let Some(p) = rest.find('&') {
        out.push_str(&rest[..p]);
        rest = &rest[p..];
        let Some(semi) = rest.find(';') else { break };
        let name = &rest[1..semi];
        let c = match name {
            "amp" => Some('&'),
            "lt" => Some('<'),
            "gt" => Some('>'),
            "quot" => Some('"'),
            "apos" => Some('\''),
            _ => name
                .strip_prefix("#x")
                .or_else(|| name.strip_prefix("#X"))
                .map(|h| u32::from_str_radix(h, 16))
                .or_else(|| name.strip_prefix('#').map(str::parse))
                .and_then(Result::ok)
                .and_then(char::from_u32),
        };
        if let Some(c) = c {
            out.push(c);
        }
        rest = &rest[semi + 1..];
    }
    out.push_str(rest);
}

// ---------- Звіт ----------

struct StoreCols {
    store: ReportStore,
    from: usize,
    barcode: usize,
    qty: usize,
}

#[derive(Default)]
struct ReportBuilder {
    name_col: Option<usize>,
    code_col: Option<usize>,
    article_col: Option<usize>,
    stores: Vec<StoreCols>,
    products_started: bool,
    no_barcode: u32,
    index: HashMap<String, usize>,
    items: Vec<Acc>,
}

/// Товар під час розбору: кількість за номером складу (рядки кодів — лише наприкінці).
struct Acc {
    barcode: String,
    name: String,
    code: String,
    article: String,
    q: Vec<(u16, f64)>,
}

const QTY: [&str; 4] = ["остат", "колич", "кільк", "залиш"];

fn cell<S: AsRef<str>>(row: &[S], col: Option<usize>) -> &str {
    col.and_then(|c| row.get(c)).map_or("", |s| s.as_ref().trim())
}

impl ReportBuilder {
    fn row<S: AsRef<str>>(&mut self, row: &[S]) {
        let Some(name_col) = self.name_col else {
            // Шапка — рядок з «Номенклатура» і складами «ЧО NN» (у заголовку звіту теж буває «Номенклатура»).
            let Some(i) = row.iter().position(|t| t.as_ref().to_lowercase().contains("номенклатур"))
            else {
                return;
            };
            let found: Vec<StoreCols> = row
                .iter()
                .enumerate()
                .filter_map(|(c, t)| {
                    store(t.as_ref()).map(|store| StoreCols { store, from: c, barcode: c, qty: c + 1 })
                })
                .collect();
            if found.is_empty() {
                return;
            }
            self.name_col = Some(i);
            self.stores = found;
            self.code_col = row.iter().position(|t| t.as_ref().trim().to_lowercase() == "код");
            self.article_col = row.iter().position(|t| t.as_ref().trim().to_lowercase() == "артикул");
            return;
        };
        // Підшапка: «Штрих код | Конечный остаток», «Количество» — уточнюємо колонки складів.
        if !self.products_started && self.sub_header(row) {
            return;
        }
        let name = row.get(name_col).map_or("", |s| s.as_ref().trim());
        if name.is_empty() || is_total(row, name_col) {
            return;
        }
        self.products_started = true;

        let Some(barcode) =
            self.stores.iter().find_map(|s| row.get(s.barcode).and_then(|t| clean_barcode(t.as_ref())))
        else {
            self.no_barcode += 1;
            return;
        };
        let (title, code, article) = if self.code_col.is_some() || self.article_col.is_some() {
            (name.to_string(), cell(row, self.code_col).to_string(), cell(row, self.article_col).to_string())
        } else {
            split_name_code_article(name)
        };
        let mut q: Vec<(u16, f64)> = Vec::new();
        for (k, s) in self.stores.iter().enumerate() {
            let Some(v) = number(row.get(s.qty).map(|t| t.as_ref())) else { continue };
            if v > 0.0 && v.is_finite() {
                q.push((k as u16, v));
            }
        }
        match self.index.get(&barcode) {
            Some(&i) => self.items[i].q.extend(q),
            // Порожня кількість у всіх складах — товару немає ніде: не пишемо.
            None if !q.is_empty() => {
                self.index.insert(barcode.clone(), self.items.len());
                self.items.push(Acc { barcode, name: title, code, article, q });
            }
            None => {}
        }
    }

    /// Рядок підшапки — якщо в колонках складів є «штрих» або «остаток / количество».
    fn sub_header<S: AsRef<str>>(&mut self, row: &[S]) -> bool {
        let mut hit = false;
        let froms: Vec<usize> = self.stores.iter().map(|s| s.from).collect();
        for (k, s) in self.stores.iter_mut().enumerate() {
            let until = froms.get(k + 1).copied().unwrap_or(s.from + 2).min(row.len());
            for (c, text) in row.iter().enumerate().take(until).skip(s.from) {
                let t = text.as_ref().to_lowercase();
                if t.contains("штрих") {
                    s.barcode = c;
                    hit = true;
                } else if QTY.iter().any(|w| t.contains(w)) {
                    s.qty = c;
                    hit = true;
                }
            }
        }
        hit
    }

    fn finish(self) -> Result<StockReport, CoreError> {
        if self.name_col.is_none() {
            return Err(stock_error(
                "Не знайшли шапку звіту: потрібна колонка «Номенклатура, Код, Артикул».",
            ));
        }
        if self.stores.is_empty() {
            return Err(stock_error("У шапці звіту немає складів «ЧО NN …»."));
        }
        // Склади без повторів коду; колонка звіту → номер складу.
        let mut stores: Vec<ReportStore> = Vec::new();
        let slot: Vec<usize> = self
            .stores
            .into_iter()
            .map(|s| match stores.iter().position(|x| x.code == s.store.code) {
                Some(i) => i,
                None => {
                    stores.push(s.store);
                    stores.len() - 1
                }
            })
            .collect();
        let items = self
            .items
            .into_iter()
            .map(|a| {
                // Кілька колонок одного коду (дубль складу) і повтори штрихкоду — сумуємо.
                let mut qty = vec![0.0; stores.len()];
                for (k, v) in a.q {
                    qty[slot[k as usize]] += v;
                }
                ReportItem { barcode: a.barcode, name: a.name, code: a.code, article: a.article, qty }
            })
            .collect();
        Ok(StockReport { stores, items, no_barcode: self.no_barcode })
    }
}

fn is_total<S: AsRef<str>>(row: &[S], name_col: usize) -> bool {
    row.iter().take(name_col + 1).any(|t| {
        let mut c = t.as_ref().trim_start().chars().flat_map(char::to_lowercase);
        "итог".chars().all(|w| c.next() == Some(w))
    })
}

/// Слова, з яких починається назва торгового центру, а не місто.
const MALL: [&str; 7] = ["ТЦ", "ТРЦ", "ТД", "ТРК", "ТК", "ТРЦ.", "ТЦ."];

/// «ЧО 22 Київ (ТЦ Ocean Plaza)» → склад; місто — текст після коду до дужки.
pub fn store(text: &str) -> Option<ReportStore> {
    let t = text.trim();
    let mut chars = t.chars().peekable();
    if !matches!(chars.next(), Some('Ч' | 'ч')) || !matches!(chars.next(), Some('О' | 'о' | 'O' | 'o')) {
        return None;
    }
    while chars.peek().is_some_and(|c| c.is_whitespace()) {
        chars.next();
    }
    let mut code = String::new();
    while let Some(c) = chars.peek().copied().filter(char::is_ascii_digit) {
        code.push(c);
        chars.next();
    }
    if code.is_empty() || code.len() > 4 {
        return None;
    }
    let rest: String = chars.collect();
    let rest = rest.trim();
    // «Біла Церква (ТЦ …)» → «Біла Церква»; без дужок: «Малехів ТЦ Обрій» → «Малехів», «Умань LOMO» → «Умань».
    let before = rest.split('(').next().unwrap_or("").trim();
    let words: Vec<&str> = before
        .split_whitespace()
        .take_while(|w| {
            !MALL.contains(&w.to_uppercase().as_str()) && !w.chars().all(|c| c.is_ascii_alphanumeric())
        })
        .collect();
    let city = words.join(" ").trim_end_matches([',', '.', '-', '–']).trim().to_string();
    Some(ReportStore { code, name: t.split_whitespace().collect::<Vec<_>>().join(" "), city })
}

/// «назва, КОД, артикул» — ділимо з кінця: у назві бувають коми, артикул може бути порожнім.
/// Код 1С — три великі латинські літери й шість цифр («BOC123456»).
pub fn split_name_code_article(name: &str) -> (String, String, String) {
    let bytes = name.as_bytes();
    let mut i = name.len();
    while let Some(p) = name[..i].rfind(", ") {
        let code = &bytes[p + 2..];
        let ok = code.len() >= 9
            && code[..3].iter().all(u8::is_ascii_uppercase)
            && code[3..9].iter().all(u8::is_ascii_digit)
            && (code.len() == 9 || code[9] == b',');
        if ok {
            let article = name[p + 2 + 9..].trim_start_matches(',');
            let article = article.strip_prefix(' ').unwrap_or(article);
            return (
                name[..p].trim().to_string(),
                name[p + 2..p + 11].to_string(),
                article.trim().to_string(),
            );
        }
        i = p;
    }
    (name.to_string(), String::new(), String::new())
}

/// Число з клітинки: пробіли (і нерозривні) прибираємо, кома — десяткова.
pub fn number(s: Option<&str>) -> Option<f64> {
    let s = s?;
    // Звичайне число («3», «2.5») — без копіювання.
    if !s.is_empty() && s.bytes().all(|b| b.is_ascii_digit() || matches!(b, b'.' | b'-' | b'+' | b'e' | b'E'))
    {
        return s.parse().ok();
    }
    let t: String = s
        .chars()
        .filter(|c| !c.is_whitespace() && *c != '\u{a0}')
        .map(|c| if c == ',' { '.' } else { c })
        .collect();
    if t.is_empty() {
        return None;
    }
    t.parse().ok()
}

/// Штрихкод: лише цифри; Excel інколи пише його як 4.82E+12 — розгортаємо без втрати цифр.
pub fn clean_barcode(s: &str) -> Option<String> {
    let t = s.trim();
    if t.is_empty() {
        return None;
    }
    let p = if t.contains(['E', 'e']) { plain(t).unwrap_or_else(|| t.to_string()) } else { t.to_string() };
    let digits: String = p.chars().filter(char::is_ascii_digit).collect();
    (!digits.is_empty()).then_some(digits)
}

/// «4.820000000001E12» → «4820000000001» (точно, без f64). Не число — `None`.
fn plain(t: &str) -> Option<String> {
    let (mantissa, exp) = t.split_once(['E', 'e'])?;
    let exp: i64 = exp.trim_start_matches('+').parse().ok()?;
    let negative = mantissa.starts_with('-');
    let mantissa = mantissa.trim_start_matches(['+', '-']);
    let (int, frac) = mantissa.split_once('.').unwrap_or((mantissa, ""));
    if int.is_empty() && frac.is_empty() || !int.chars().chain(frac.chars()).all(|c| c.is_ascii_digit()) {
        return None;
    }
    let digits = format!("{int}{frac}");
    let point = int.len() as i64 + exp;
    let s = if point <= 0 {
        format!("0.{}{}", "0".repeat((-point) as usize), digits)
    } else if point as usize >= digits.len() {
        format!("{digits}{}", "0".repeat(point as usize - digits.len()))
    } else {
        format!("{}.{}", &digits[..point as usize], &digits[point as usize..])
    };
    // Як BigDecimal.stripTrailingZeros().toPlainString(): без зайвих нулів.
    let s = if s.contains('.') { s.trim_end_matches('0').trim_end_matches('.').to_string() } else { s };
    let s = s.trim_start_matches('0');
    let s = if s.is_empty() || s.starts_with('.') { format!("0{s}") } else { s.to_string() };
    Some(if negative { format!("-{s}") } else { s })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn stores_and_cities() {
        let s = store("ЧО 22 Київ (ТЦ Ocean Plaza)").unwrap();
        assert_eq!((s.code.as_str(), s.city.as_str()), ("22", "Київ"));
        assert_eq!(store("  Чо  7  Біла  Церква (ТЦ «Гермес»)").unwrap().city, "Біла Церква");
        assert_eq!(store("ЧO 12 Малехів ТЦ Обрій").unwrap().city, "Малехів");
        assert_eq!(store("ЧО 31 Умань LOMO").unwrap().city, "Умань");
        assert_eq!(store("ЧО 5 Одеса, ТРЦ").unwrap().city, "Одеса");
        assert_eq!(store("ЧО 22 Київ  (ТЦ  X)").unwrap().name, "ЧО 22 Київ (ТЦ X)");
        assert!(store("ЧО 12345 Київ").is_none());
        assert!(store("Номенклатура").is_none());
        assert!(store("ЧО Київ").is_none());
    }

    #[test]
    fn name_code_article_from_the_end() {
        assert_eq!(
            split_name_code_article("Лялька, рожева, BOC123456, 42233"),
            ("Лялька, рожева".into(), "BOC123456".into(), "42233".into())
        );
        assert_eq!(
            split_name_code_article("Лялька, BOC123456"),
            ("Лялька".into(), "BOC123456".into(), "".into())
        );
        assert_eq!(
            split_name_code_article("Лялька, BOC123456,42233"),
            ("Лялька".into(), "BOC123456".into(), "42233".into())
        );
        // Останній збіг: «, ODR000001, …» усередині назви не плутає.
        assert_eq!(
            split_name_code_article("Набір, ODR000001, з ODR, BOC000002, A-1, B"),
            ("Набір, ODR000001, з ODR".into(), "BOC000002".into(), "A-1, B".into())
        );
        assert_eq!(split_name_code_article("Без коду"), ("Без коду".into(), "".into(), "".into()));
    }

    #[test]
    fn barcodes_and_numbers() {
        assert_eq!(clean_barcode("4820000000001").as_deref(), Some("4820000000001"));
        assert_eq!(clean_barcode("4.820000000001E12").as_deref(), Some("4820000000001"));
        assert_eq!(clean_barcode("4.82E+12").as_deref(), Some("4820000000000"));
        assert_eq!(clean_barcode(" 482-000 "), Some("482000".into()));
        assert_eq!(clean_barcode("—"), None);
        assert_eq!(number(Some("1 234,5")), Some(1234.5));
        assert_eq!(number(Some("1\u{a0}000")), Some(1000.0));
        assert_eq!(number(Some("")), None);
        assert_eq!(number(Some("abc")), None);
        assert_eq!(column_index(b"A1"), 0);
        assert_eq!(column_index(b"AB12"), 27);
    }

    fn report(rows: &[&[&str]]) -> Result<StockReport, CoreError> {
        let mut b = ReportBuilder::default();
        for r in rows {
            b.row(&r.iter().map(|s| s.to_string()).collect::<Vec<_>>());
        }
        b.finish()
    }

    #[test]
    fn header_subheader_items_totals() {
        let r = report(&[
            &["Ведомость по партиям товаров на складах"],
            &["", "Номенклатура, Код, Артикул", "ЧО 22 Київ (ТЦ А)", "", "ЧО 62 Одеса (ТРЦ Б)", ""],
            &["", "", "Штрих код", "Конечный остаток", "Штрих код", "Конечный остаток"],
            &["", "", "", "Количество", "", "Количество"],
            &["1", "Лялька, BOC000001, 42233", "4820000000001", "3", "4820000000001", "2"],
            &["2", "М'яч, BOC000002", "", "", "4820000000002", "0"],
            &["3", "Без штрихкоду, BOC000003", "", "5", "", ""],
            &["4", "Лялька, BOC000001, 42233", "4820000000001", "1", "", ""],
            &["Итого", "", "", "100", "", "50"],
        ])
        .unwrap();
        assert_eq!(r.stores.iter().map(|s| s.code.as_str()).collect::<Vec<_>>(), ["22", "62"]);
        assert_eq!(r.items.len(), 1, "М'яч з нулем ніде — не пишемо");
        let doll = &r.items[0];
        assert_eq!(
            (doll.name.as_str(), doll.code.as_str(), doll.article.as_str()),
            ("Лялька", "BOC000001", "42233")
        );
        assert_eq!(doll.qty_in(&r.stores, "22"), 4.0, "той самий штрихкод — сумуємо");
        assert_eq!(doll.qty_in(&r.stores, "62"), 2.0);
        assert_eq!(r.no_barcode, 1);
    }

    #[test]
    fn separate_code_and_article_columns() {
        let r = report(&[
            &["Номенклатура", "Код", "Артикул", "ЧО 5 Львів", ""],
            &["Конструктор", "BOC9", " 60510 ", "4820000000009", "7"],
        ])
        .unwrap();
        assert_eq!(
            (r.items[0].name.as_str(), r.items[0].code.as_str(), r.items[0].article.as_str()),
            ("Конструктор", "BOC9", "60510")
        );
        assert_eq!(r.items[0].qty_in(&r.stores, "5"), 7.0);
    }

    #[test]
    fn errors_in_ukrainian() {
        let e = report(&[&["щось"]]).unwrap_err().to_string();
        assert!(e.contains("Не знайшли шапку звіту"), "{e}");
        let e = parse_stock_report_bytes(b"not a zip").unwrap_err().to_string();
        assert!(e.contains(".xlsx"), "{e}");
    }

    fn rows_quick(xml: &str, strings: &[String]) -> Vec<Vec<String>> {
        let mut out = Vec::new();
        read_sheet(xml.as_bytes(), strings, |r| out.push(r.iter().map(|s| s.to_string()).collect())).unwrap();
        out
    }

    fn rows_fast(xml: &str, strings: &[String]) -> Option<Vec<Vec<String>>> {
        let mut out = Vec::new();
        let ok = scan_sheet(xml.as_bytes(), strings, |r| out.push(r.iter().map(|s| s.to_string()).collect()))
            .unwrap();
        ok.then_some(out)
    }

    #[test]
    fn fast_scanner_matches_quick_xml() {
        let strings: Vec<String> = vec!["Номенклатура".into(), "ЧО 01 Київ".into(), "A & B".into()];
        let xml = r#"<?xml version="1.0" encoding="UTF-8"?>
<worksheet xmlns="x" xmlns:mc="m"><mc:AlternateContent/><sheetData>
<row r="1"><c r="A1" t="s"><v>0</v></c><c r="C1" s="1" t="s"><v> 1 </v></c></row>
<row r="2"/>
<!-- коментар <row> -->
<row r="3" spans="1:4"><c r="A3" t="inlineStr"><is><r><t xml:space="preserve">Lego &amp; </t></r><r><t>Duplo &#1031;&#x0407; &lt;&gt;&quot;&apos;</t></r></is></c><c r="B3" s="3"/><c r="D3"><f>B3&gt;0</f><v>4820000000001</v></c></row>
<row><c t="s"><v>2</v></c><c><v>2.5</v></c><c t="s"><v>99</v></c></row>
<row r="5"><c r="AB5"><v>x</v></c></row>
</sheetData><tableParts count="0"/></worksheet>"#;
        let quick = rows_quick(xml, &strings);
        assert_eq!(rows_fast(xml, &strings).unwrap(), quick);
        assert_eq!(quick[2][0], "Lego & Duplo ЇЇ <>\"'");
        assert_eq!(quick[2][3], "4820000000001");
        assert_eq!(quick[3], ["A & B", "2.5", ""]);
        assert_eq!(quick[4].len(), 28);

        // Великий аркуш — рядки перетинають межі шматків читання.
        let mut big = String::from("<worksheet><sheetData>");
        for r in 0..20_000 {
            big.push_str(&format!(
                r#"<row r="{r}"><c r="A{r}" t="s"><v>{}</v></c><c r="B{r}"><v>{r}.5 &amp; Ї</v></c></row>"#,
                r % 3
            ));
        }
        big.push_str("</sheetData></worksheet>");
        assert!(big.len() > 3 << 18);
        assert_eq!(rows_fast(&big, &strings).unwrap(), rows_quick(&big, &strings));

        // Префікси й CDATA — швидкий сканер відмовляється, читає quick-xml.
        assert!(rows_fast(
            r#"<x:worksheet><x:sheetData><x:row><x:c><x:v>1</x:v></x:c></x:row></x:sheetData></x:worksheet>"#,
            &strings
        )
        .is_none());
        assert!(rows_fast(r#"<worksheet><sheetData><row><c t="inlineStr"><is><t><![CDATA[a<b]]></t></is></c></row></sheetData></worksheet>"#, &strings).is_none());
    }
}
