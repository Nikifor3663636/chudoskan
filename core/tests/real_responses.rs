//! Тесты на ответах, снятых с chudo-ostriv.com.ua 09.11.2026.
//! Если сайт поменяет разметку — сохраните новый ответ сюда и поправьте парсер.

use chudo_core::graphql::{parse_details, parse_search};
use chudo_core::shops::parse_shops;
use chudo_core::upc::{upc_candidates, upc_title};
use chudo_core::StockStatus;

fn fixture(name: &str) -> String {
    std::fs::read_to_string(format!("{}/tests/fixtures/{name}", env!("CARGO_MANIFEST_DIR"))).expect("fixture")
}

#[test]
fn search_by_article_finds_exact_lego() {
    let r = parse_search(&fixture("search_10698.json"), "10698").unwrap();
    assert_eq!(r.len(), 1);
    let p = &r[0];
    assert!(p.exact_match);
    assert_eq!(p.id, 1233);
    assert_eq!(p.stock, StockStatus::InStock);
    let price = p.price.as_ref().unwrap();
    assert_eq!((price.final_price, price.regular_price), (2189.0, 2499.0));
    assert!(price.discount_percent > 12.0);
}

#[test]
fn exact_match_is_moved_to_top() {
    let r = parse_search(&fixture("search_fuzzy.json"), " 64103 ").unwrap();
    assert_eq!(r[0].id, 36501);
    assert!(r[0].exact_match);
    assert!(r[1..].iter().all(|p| !p.exact_match));
    // плейсхолдер вместо фото отброшен, отсутствующий суффикс → .html
    assert_eq!(r[1].image, None);
    assert_eq!(r[2].url_suffix, ".html");
    assert_eq!(r[2].stock, StockStatus::Unknown);
}

#[test]
fn details_sorted_gallery_and_clean_text() {
    let d = parse_details(&fixture("details_64103.json")).unwrap();
    assert_eq!(d.article.as_deref(), Some("64103"));
    assert_eq!(d.stock, StockStatus::OutOfStock);
    assert_eq!(d.images.len(), 2, "disabled image skipped");
    assert!(d.images[0].ends_with("_1.jpeg"));
    assert!(d.description.starts_with("Комфорт"));
    assert!(!d.description.contains('<'));
    assert_eq!(d.categories.len(), 2);
}

#[test]
fn shops_mixed_availability() {
    let s = parse_shops(&fixture("shops_kyiv_1233.json")).unwrap();
    assert_eq!(s.len(), 3);
    assert_eq!(s.iter().filter(|x| x.available).count(), 2);
    assert!(s[1].address.contains("Борщагівка"));
    assert!(!s[1].available);
}

#[test]
fn upc_resolves_lego_set_number() {
    let json = fixture("upc_5702015357197.json");
    let c = upc_candidates(&json, "5702015357197", 5);
    assert_eq!(c[0], "10698");
    assert!(!c.contains(&"3789627".to_string()), "мусорное поле model не используется");
    assert!(upc_title(&json).unwrap().contains("Lego"));
}

// Категорії зняті з сайту 28.11.2026 (запит build_categories_body).
#[test]
fn categories_menu_in_site_order() {
    use chudo_core::graphql::parse_categories;
    let c = parse_categories(&fixture("categories_ua.json")).unwrap();
    let names: Vec<&str> = c.iter().map(|x| x.name.as_str()).collect();
    assert_eq!(names[0], "Конструктори", "сортування за позицією меню");
    assert_eq!(c[0].count, 2234);
    assert_eq!(c[0].uid, "Mjc=");
    assert!(!names.contains(&"Іграшки"), "категорія на весь каталог прихована");
    assert!(names.iter().all(|n| !n.to_lowercase().contains("тест")), "тестові приховані");
    assert_eq!(names.iter().filter(|n| **n == "Конструктори").count(), 1, "повтор назви прибрано");
    assert!(names.iter().all(|n| n.trim() == *n), "пробіли по краях прибрано");
    assert!(!c[0].children.is_empty());
    assert!(c[0].children.iter().all(|s| s.count > 0 && s.count < c[0].count));
}

#[test]
fn category_products_parse_as_search() {
    let r = parse_search(&fixture("category_konstruktory.json"), "").unwrap();
    assert_eq!(r.len(), 4);
    assert!(r.iter().all(|p| !p.exact_match));
    assert!(r[0].price.is_some());
}

/// Меню з головної chudo-ostriv.com.ua/ua/ (лише `<nav class="navigation">`), знято 28.11.2026.
#[test]
fn site_menu_like_mobile_site() {
    use chudo_core::menu::{menu_target, parse_site_menu};
    let menu = parse_site_menu(&fixture("menu_ua.html"));
    let names: Vec<&str> = menu.iter().map(|s| s.name.as_str()).collect();
    assert_eq!(names.len(), 17, "{names:?}");
    assert_eq!(names[0], "Конструктори");
    assert_eq!(names[16], "Іграшки для тварин");
    let k = &menu[0];
    assert_eq!(k.path, "konstruktory.html");
    assert_eq!(k.popular.len(), 4);
    assert_eq!(k.popular[0].name, "Конструктори класичні");
    let lego = &k.groups[0];
    assert_eq!(lego.name, "Конструктори LEGO");
    assert_eq!(lego.path, "brands/lego");
    assert_eq!(lego.items[0].name, "LEGO Ninjago");
    assert!(k.groups.iter().all(|g| !g.name.starts_with("Всі товари")));
    let age = k.groups.iter().find(|g| g.name == "Конструктори за віком").unwrap();
    let by_type = k.groups.iter().find(|g| g.name == "Конструктори за типом").unwrap();
    assert_eq!(by_type.path, "", "заголовок без посилання");
    assert!(by_type.items.len() > 5);
    assert_eq!(
        age.items.iter().map(|i| i.name.as_str()).collect::<Vec<_>>(),
        ["до 2 років", "2-4 роки", "5-7 років", "8-13 років", "14+"]
    );
    let t = menu_target(&age.items[1].path);
    assert_eq!(t.category.as_deref(), Some("konstruktory.html"));
    assert_eq!(t.filters[0].code, "vozrastnaya_gruppa");
    // Кожен пункт кудись веде.
    for s in &menu {
        for g in &s.groups {
            for i in &g.items {
                assert!(!i.path.is_empty() && !i.name.is_empty(), "{} / {}", g.name, i.name);
            }
        }
    }
}
