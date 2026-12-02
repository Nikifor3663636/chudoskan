//! C-интерфейс ядра для iOS (Kotlin/Native через cinterop) и браузера (WebAssembly).
//!
//! Одна функция: `chudo_call("метод", "{аргументы JSON}")` → `{"ok": результат}` или `{"err": "текст"}`.
//! Строку-результат освобождает `chudo_free`. Android пользуется UniFFI-обёрткой, а не этим файлом.

use crate::menu::{self, MenuFilter, ResolvedFilter};
use crate::model::{Lang, QueryKind};
use crate::{barcode, graphql, guard, regions, shops, upc, urls};
use serde::Deserialize;
use serde_json::{json, Value};
use std::ffi::{c_char, CStr, CString};

#[derive(Deserialize, Default)]
#[serde(rename_all = "camelCase", default)]
struct Args {
    input: String,
    kind: Option<QueryKind>,
    code: String,
    query: String,
    page_size: u32,
    url_key: String,
    url_suffix: String,
    json: String,
    status: u16,
    body: String,
    barcode: String,
    limit: u32,
    lang: Option<Lang>,
    product_id: i64,
    region: String,
    jsons: Vec<String>,
    filters: Vec<MenuFilter>,
    resolved: Vec<ResolvedFilter>,
}

fn ok<T: serde::Serialize>(v: T) -> Value {
    json!({ "ok": v })
}

fn err(e: impl ToString) -> Value {
    json!({ "err": e.to_string() })
}

/// Выполнить метод ядра; вход и выход — JSON (без C-указателей, удобно тестировать).
pub fn dispatch(method: &str, args_json: &str) -> Value {
    let a: Args = match serde_json::from_str(if args_json.trim().is_empty() { "{}" } else { args_json }) {
        Ok(a) => a,
        Err(e) => return err(format!("bad args: {e}")),
    };
    let lang = a.lang.unwrap_or(Lang::Ua);
    match method {
        "classify_query" => ok(barcode::classify_query(&a.input)),
        "is_barcode" => match a.kind {
            Some(k) => ok(barcode::is_barcode(k)),
            None => err("kind required"),
        },
        "ean13_full" => barcode::ean13_full(&a.code).map(ok).unwrap_or_else(err),
        "ean13_bars" => barcode::ean13_bars(&a.code).map(ok).unwrap_or_else(err),
        "internal_ean13" => ok(barcode::internal_ean13(&a.code)),
        "build_search_body" => ok(graphql::build_search_body(&a.query, a.page_size)),
        "build_details_body" => ok(graphql::build_details_body(&a.url_key)),
        "parse_search" => graphql::parse_search(&a.json, &a.query).map(ok).unwrap_or_else(err),
        "parse_details" => graphql::parse_details(&a.json).map(ok).unwrap_or_else(err),
        "parse_shops" => shops::parse_shops(&a.json).map(ok).unwrap_or_else(err),
        "detect_block" => ok(guard::detect_block(a.status, &a.body)),
        "regions" => ok(regions::regions()),
        "default_region" => ok(regions::default_region()),
        "upc_candidates" => ok(upc::upc_candidates(&a.json, &a.barcode, a.limit)),
        "upc_title" => ok(upc::upc_title(&a.json)),
        "graphql_url" => ok(urls::graphql_url()),
        "store_header" => ok(urls::store_header(lang)),
        "product_url" => ok(urls::product_url(lang, &a.url_key, &a.url_suffix)),
        "shops_url" => ok(urls::shops_url(lang, a.product_id, &a.region)),
        "site_search_url" => ok(urls::site_search_url(lang, &a.query)),
        "upc_lookup_url" => ok(urls::upc_lookup_url(&a.barcode)),
        // Меню каталогу сайту (веб і iPhone; Android — через UniFFI).
        "home_url" => ok(urls::home_url(lang)),
        "parse_site_menu" => ok(menu::parse_site_menu(&a.body)),
        "menu_target" => ok(menu::menu_target(&a.input)),
        "build_route_body" => ok(menu::build_route_body(&a.input)),
        "parse_route_category" => menu::parse_route_category(&a.json).map(ok).unwrap_or_else(err),
        "build_category_products_body" => ok(graphql::build_category_products_body(&a.code, a.page_size)),
        "build_filter_options_body" => ok(menu::build_filter_options_body(&a.code)),
        "resolve_menu_filters" => ok(menu::resolve_menu_filters(a.jsons, a.filters)),
        "build_filtered_products_body" => {
            ok(menu::build_filtered_products_body(&a.code, a.resolved, a.page_size))
        }
        "parse_total_count" => ok(menu::parse_total_count(&a.json)),
        _ => err(format!("unknown method: {method}")),
    }
}

/// # Safety
/// `method` и `args_json` — валидные C-строки UTF-8 (или NULL). Результат освободить через [chudo_free].
#[no_mangle]
pub unsafe extern "C" fn chudo_call(method: *const c_char, args_json: *const c_char) -> *mut c_char {
    let read = |p: *const c_char| {
        if p.is_null() {
            String::new()
        } else {
            CStr::from_ptr(p).to_string_lossy().into_owned()
        }
    };
    let out = std::panic::catch_unwind(|| dispatch(&read(method), &read(args_json)).to_string())
        .unwrap_or_else(|_| err("panic in core").to_string());
    CString::new(out).unwrap_or_default().into_raw()
}

/// # Safety
/// `p` — строка, полученная из [chudo_call], освобождается один раз.
#[no_mangle]
pub unsafe extern "C" fn chudo_free(p: *mut c_char) {
    if !p.is_null() {
        drop(CString::from_raw(p));
    }
}

/// Буфер в памяти WebAssembly под C-строку (браузер пишет туда метод и аргументы, с нулём в конце).
/// Освобождается тем же [chudo_free] после [chudo_call].
#[cfg(target_arch = "wasm32")]
#[no_mangle]
pub extern "C" fn chudo_alloc(len: usize) -> *mut c_char {
    CString::new(vec![b' '; len]).map(CString::into_raw).unwrap_or(std::ptr::null_mut())
}

/// Буфер під байти файлу (браузер копіює туди звіт 1С .xlsx). Звільняє [chudo_stock_report].
#[no_mangle]
pub extern "C" fn chudo_bytes(len: usize) -> *mut u8 {
    let mut v = std::mem::ManuallyDrop::new(vec![0u8; len]);
    v.as_mut_ptr()
}

/// Звіт 1С «Ведомость по партиям» з байтів (адмінка в браузері): `{"ok": StockReport}` / `{"err": "текст"}`.
/// Той самий розбір, що на Android, — у рази швидший за JavaScript.
///
/// # Safety
/// `ptr`/`len` — буфер з [chudo_bytes] того ж розміру; функція його звільняє. Результат — через [chudo_free].
#[no_mangle]
pub unsafe extern "C" fn chudo_stock_report(ptr: *mut u8, len: usize) -> *mut c_char {
    let bytes = Vec::from_raw_parts(ptr, len, len);
    // Відповідь пишемо одразу в рядок, без дерева `Value`: на 50 тис. товарів це третина часу.
    #[derive(serde::Serialize)]
    struct Ok<'a> {
        ok: &'a crate::stock_report::StockReport,
    }
    let out = std::panic::catch_unwind(|| match crate::stock_report::parse_stock_report_bytes(&bytes) {
        Ok(r) => serde_json::to_string(&Ok { ok: &r }).unwrap_or_else(|e| err(e).to_string()),
        Err(e) => err(e).to_string(),
    })
    .unwrap_or_else(|_| err("panic in core").to_string());
    CString::new(out).unwrap_or_default().into_raw()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn classify_and_enums_use_kotlin_names() {
        let v = dispatch("classify_query", r#"{"input":"4820000000000"}"#);
        assert_eq!(v["ok"]["kind"], "EAN13");
        let v = dispatch("is_barcode", r#"{"kind":"EAN13"}"#);
        assert_eq!(v["ok"], true);
    }

    #[test]
    fn urls_with_lang() {
        let v = dispatch("shops_url", r#"{"lang":"UA","productId":36501,"region":"odesa"}"#);
        assert!(v["ok"].as_str().unwrap().ends_with("/ua/multiwarehouse/shops/index/?id=36501&region=odesa"));
    }

    #[test]
    fn errors_are_reported() {
        assert!(dispatch("parse_details", r#"{"json":"not json"}"#)["err"].is_string());
        assert!(dispatch("nope", "{}")["err"].as_str().unwrap().contains("unknown"));
    }

    #[test]
    fn menu_methods_through_json() {
        let t = dispatch("menu_target", r#"{"input":"konstruktory/f/seriya:lego-ninjago.html"}"#);
        assert_eq!(t["ok"]["category"], "konstruktory.html");
        assert_eq!(t["ok"]["filters"][0]["code"], "seriya");
        let r = dispatch(
            "resolve_menu_filters",
            r#"{"jsons":["{}"],"filters":[{"code":"seriya","slugs":["x"]}]}"#,
        );
        assert!(r["ok"].is_null());
        let b = dispatch(
            "build_filtered_products_body",
            r#"{"code":"Mjc=","resolved":[{"code":"seriya","values":["12"]}],"pageSize":60}"#,
        );
        assert!(b["ok"].as_str().unwrap().contains("seriya"));
        assert!(dispatch("parse_site_menu", r#"{"body":"<html></html>"}"#)["ok"]
            .as_array()
            .unwrap()
            .is_empty());
        assert_eq!(dispatch("parse_total_count", r#"{"json":"{}"}"#)["ok"], serde_json::Value::Null);
    }

    #[test]
    fn regions_are_camel_case_records() {
        let v = dispatch("regions", "");
        assert!(v["ok"].as_array().unwrap().iter().any(|r| r["code"] == "odesa"));
    }

    #[test]
    fn c_abi_roundtrip() {
        let m = CString::new("default_region").unwrap();
        let a = CString::new("{}").unwrap();
        unsafe {
            let p = chudo_call(m.as_ptr(), a.as_ptr());
            let s = CStr::from_ptr(p).to_str().unwrap().to_owned();
            chudo_free(p);
            assert_eq!(s, r#"{"ok":"odesa"}"#);
        }
    }
}
