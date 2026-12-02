//! Заміри швидкості ядра: `cargo run --release --example bench [items] [stores]`.
//! Звіт 1С — синтетичний .xlsx (як «Ведомость по партиям»), меню й пошук — справжні відповіді сайту з tests/fixtures.

use chudo_core::{ffi_c, graphql, menu, stock_report};
use flate2::{write::DeflateEncoder, Compression};
use std::io::Write;
use std::time::{Duration, Instant};

fn time<T>(label: &str, runs: u32, mut f: impl FnMut() -> T) -> T {
    let mut best = Duration::MAX;
    let mut out = None;
    for _ in 0..runs {
        let t = Instant::now();
        out = Some(std::hint::black_box(f()));
        best = best.min(t.elapsed());
    }
    println!("{label:<34} {:>9.2} ms", best.as_secs_f64() * 1e3);
    out.unwrap()
}

fn col(mut n: usize) -> String {
    let mut s = Vec::new();
    n += 1;
    while n > 0 {
        s.push(b'A' + ((n - 1) % 26) as u8);
        n = (n - 1) / 26;
    }
    s.reverse();
    String::from_utf8(s).unwrap()
}

/// Звіт: шапка «Номенклатура | ЧО NN Місто …», підшапка «Штрих код | Конечный остаток», товари, «Итого».
fn report(items: usize, stores: usize) -> Vec<u8> {
    let mut strings: Vec<String> = Vec::new();
    let mut sheet = String::with_capacity(items * stores * 40);
    sheet.push_str(r#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>"#);
    let mut s = |row: &mut String, r: usize, c: usize, text: String| {
        strings.push(text);
        row.push_str(&format!(r#"<c r="{}{r}" s="2" t="s"><v>{}</v></c>"#, col(c), strings.len() - 1));
    };
    let cities = [
        "Київ (ТЦ Ocean Plaza)",
        "Львів ТЦ Victoria Gardens",
        "Одеса",
        "Біла Церква (ТРЦ Гермес)",
        "Умань LOMO",
    ];
    let mut row = String::from(r#"<row r="1">"#);
    s(&mut row, 1, 0, "Номенклатура, Код, Артикул".into());
    for k in 0..stores {
        s(&mut row, 1, 1 + 2 * k, format!("ЧО {:02} {}", k + 1, cities[k % cities.len()]));
    }
    sheet.push_str(&row);
    sheet.push_str("</row>");
    let mut row = String::from(r#"<row r="2">"#);
    for k in 0..stores {
        s(&mut row, 2, 1 + 2 * k, "Штрих код".into());
        s(&mut row, 2, 2 + 2 * k, "Конечный остаток".into());
    }
    sheet.push_str(&row);
    sheet.push_str("</row>");
    let mut rng = 0x2545_f491_4f6c_dd1du64;
    let mut next = || {
        rng ^= rng << 13;
        rng ^= rng >> 7;
        rng ^= rng << 17;
        rng
    };
    for i in 0..items {
        let r = i + 3;
        let mut row = format!(r#"<row r="{r}" spans="1:{}">"#, 1 + 2 * stores);
        s(
            &mut row,
            r,
            0,
            format!("Конструктор LEGO City Пожежна станція №{i}, BOC{:06}, 60{i:05}", i % 1_000_000),
        );
        let barcode = 4_820_000_000_000u64 + i as u64;
        for k in 0..stores {
            let (b, q) = (col(1 + 2 * k), col(2 + 2 * k));
            if next() % 4 == 0 {
                // Товар є в магазині: штрихкод числом, кількість.
                row.push_str(&format!(
                    r#"<c r="{b}{r}" s="3"><v>{barcode}</v></c><c r="{q}{r}" s="4"><v>{}</v></c>"#,
                    next() % 20 + 1
                ));
            } else {
                row.push_str(&format!(r#"<c r="{b}{r}" s="3"/><c r="{q}{r}" s="4"/>"#));
            }
        }
        sheet.push_str(&row);
        sheet.push_str("</row>");
    }
    let r = items + 3;
    let mut row = format!(r#"<row r="{r}">"#);
    s(&mut row, r, 0, "Итого".into());
    sheet.push_str(&row);
    sheet.push_str("</row></sheetData></worksheet>");

    let mut sst = format!(
        r#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?><sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="{0}" uniqueCount="{0}">"#,
        strings.len()
    );
    for t in &strings {
        sst.push_str("<si><t>");
        sst.push_str(&t.replace('&', "&amp;").replace('<', "&lt;"));
        sst.push_str("</t></si>");
    }
    sst.push_str("</sst>");
    println!("аркуш XML: {:.1} МБ, спільних рядків: {}", sheet.len() as f64 / 1e6, strings.len());
    zip(&[("xl/sharedStrings.xml", sst.as_bytes()), ("xl/worksheets/sheet1.xml", sheet.as_bytes())])
}

/// Мінімальний zip (deflate, без CRC — ядро його не перевіряє).
fn zip(parts: &[(&str, &[u8])]) -> Vec<u8> {
    let mut out = Vec::new();
    let mut dir = Vec::new();
    for (name, data) in parts {
        let mut e = DeflateEncoder::new(Vec::new(), Compression::fast());
        e.write_all(data).unwrap();
        let packed = e.finish().unwrap();
        let offset = out.len() as u32;
        let head = |sig: u32, central: bool| {
            let mut h = Vec::new();
            h.extend(sig.to_le_bytes());
            if central {
                h.extend(20u16.to_le_bytes());
            }
            h.extend([20u16, 0, 8, 0, 0].iter().flat_map(|v| v.to_le_bytes()));
            h.extend(0u32.to_le_bytes()); // crc
            h.extend((packed.len() as u32).to_le_bytes());
            h.extend((data.len() as u32).to_le_bytes());
            h.extend((name.len() as u16).to_le_bytes());
            h.extend(0u16.to_le_bytes());
            if central {
                h.extend([0u16, 0, 0].iter().flat_map(|v| v.to_le_bytes()));
                h.extend(0u32.to_le_bytes());
                h.extend(offset.to_le_bytes());
            }
            h.extend(name.as_bytes());
            h
        };
        out.extend(head(0x0403_4b50, false));
        out.extend(&packed);
        dir.extend(head(0x0201_4b50, true));
    }
    let start = out.len() as u32;
    out.extend(&dir);
    out.extend(0x0605_4b50u32.to_le_bytes());
    out.extend([0u16, 0, parts.len() as u16, parts.len() as u16].iter().flat_map(|v| v.to_le_bytes()));
    out.extend((dir.len() as u32).to_le_bytes());
    out.extend(start.to_le_bytes());
    out.extend(0u16.to_le_bytes());
    out
}

fn main() {
    let args: Vec<usize> = std::env::args().skip(1).filter_map(|a| a.parse().ok()).collect();
    let (items, stores) = (args.first().copied().unwrap_or(50_000), args.get(1).copied().unwrap_or(60));
    let xlsx = report(items, stores);
    println!("файл .xlsx: {:.1} МБ", xlsx.len() as f64 / 1e6);
    std::fs::write(concat!(env!("CARGO_MANIFEST_DIR"), "/target/bench.xlsx"), &xlsx).unwrap();

    time("  лише розпакування аркуша", 5, || inflate_only(&xlsx));
    let r = time("звіт 1С: розбір", 5, || stock_report::parse_stock_report_bytes(&xlsx).unwrap());
    assert_eq!(r.items.len(), items);
    time("звіт 1С: розбір + JSON (веб)", 5, || {
        let p = ffi_c::chudo_bytes(xlsx.len());
        unsafe {
            std::ptr::copy_nonoverlapping(xlsx.as_ptr(), p, xlsx.len());
            let out = ffi_c::chudo_stock_report(p, xlsx.len());
            ffi_c::chudo_free(out);
        }
    });

    let fx = |f: &str| {
        std::fs::read_to_string(format!("{}/tests/fixtures/{f}", env!("CARGO_MANIFEST_DIR"))).unwrap()
    };
    let html = fx("menu_ua.html");
    time("меню сайту (178 КБ HTML)", 50, || menu::parse_site_menu(&html));
    let args = serde_json::json!({ "body": html }).to_string();
    time("меню сайту через JSON-міст", 50, || {
        ffi_c::dispatch("parse_site_menu", &args).to_string()
    });
    let cats = fx("categories_ua.json");
    time("категорії (28 КБ JSON)", 200, || graphql::parse_categories(&cats).unwrap());
    let search = fx("search_10698.json");
    time("пошук (×1000)", 20, || {
        (0..1000).map(|_| graphql::parse_search(&search, "10698").unwrap().len()).sum::<usize>()
    });
    let details = fx("details_64103.json");
    time("картка товару (×1000)", 20, || {
        (0..1000).map(|_| graphql::parse_details(&details).unwrap().name.len()).sum::<usize>()
    });
}

#[allow(dead_code)]
pub fn inflate_only(xlsx: &[u8]) -> usize {
    // Розпакування аркуша без XML: друга частина zip починається одразу після першої.
    let n = u32::from_le_bytes(xlsx[18..22].try_into().unwrap()) as usize;
    let skip = 30 + u16::from_le_bytes([xlsx[26], xlsx[27]]) as usize;
    let s2 = skip + n;
    let n2 = u32::from_le_bytes(xlsx[s2 + 18..s2 + 22].try_into().unwrap()) as usize;
    let k2 = s2 + 30 + u16::from_le_bytes([xlsx[s2 + 26], xlsx[s2 + 27]]) as usize;
    let mut d = flate2::read::DeflateDecoder::new(&xlsx[k2..k2 + n2]);
    std::io::copy(&mut d, &mut std::io::sink()).unwrap() as usize
}
