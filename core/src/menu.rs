//! Меню каталогу сайту: розділ → група → підкатегорія, як у мобільній версії chudo-ostriv.com.ua.
//!
//! Меню на сайті зібране вручну: пункти ведуть на категорії (`konstruktory/magnitnye-konstruktory.html`),
//! на категорію з фільтром (`konstruktory/f/seriya:lego-ninjago.html`) або на сторінку бренду
//! (`brands/lego`). Тут розбираємо HTML меню, розкладаємо посилання на категорію й фільтри
//! та знаходимо значення фільтрів у відповіді GraphQL.

use scraper::{ElementRef, Html, Selector};
use serde::Deserialize;
use serde_json::json;

use crate::error::CoreError;

/// Пункт меню: назва й шлях після `/ua/` (`konstruktory/konstruktory-klassicheskie.html`).
#[derive(Debug, Clone, PartialEq, uniffi::Record, serde::Serialize, Deserialize)]
pub struct MenuLink {
    pub name: String,
    pub path: String,
}

/// Група другого рівня («Конструктори LEGO») з підпунктами; без підпунктів — просте посилання.
#[derive(Debug, Clone, PartialEq, uniffi::Record, serde::Serialize, Deserialize)]
pub struct MenuGroup {
    pub name: String,
    pub path: String,
    pub items: Vec<MenuLink>,
}

/// Розділ верхнього рівня («Конструктори»): популярні категорії й групи.
#[derive(Debug, Clone, PartialEq, uniffi::Record, serde::Serialize, Deserialize)]
pub struct MenuSection {
    pub name: String,
    pub path: String,
    pub popular: Vec<MenuLink>,
    pub groups: Vec<MenuGroup>,
}

/// Фільтр із посилання: код атрибута й значення-слаги (`seriya` · [`lego-ninjago`]).
#[derive(Debug, Clone, PartialEq, uniffi::Record, serde::Serialize, Deserialize)]
pub struct MenuFilter {
    pub code: String,
    pub slugs: Vec<String>,
}

/// Куди веде пункт меню. `category` — шлях категорії для GraphQL `route` (`None` для брендів).
#[derive(Debug, Clone, PartialEq, uniffi::Record, serde::Serialize, Deserialize)]
pub struct MenuTarget {
    pub category: Option<String>,
    pub filters: Vec<MenuFilter>,
}

/// Фільтр, готовий для запиту товарів: код атрибута й id значень.
#[derive(Debug, Clone, PartialEq, uniffi::Record, serde::Serialize, Deserialize)]
pub struct ResolvedFilter {
    pub code: String,
    pub values: Vec<String>,
}

#[derive(Debug, Clone, PartialEq, uniffi::Record, serde::Serialize, Deserialize)]
pub struct RouteCategory {
    pub uid: String,
    pub count: u32,
}

const PREFIX: &str = "https://chudo-ostriv.com.ua/ua/";

fn sel(s: &str) -> Selector {
    Selector::parse(s).expect("static selector")
}

fn clean(s: &str) -> String {
    s.split_whitespace().collect::<Vec<_>>().join(" ")
}

/// Заголовок пункту (`a` чи `span`): назва з `span.name` (або весь текст) і шлях без домену;
/// у заголовка групи без посилання шлях порожній.
fn heading(a: ElementRef) -> Option<MenuLink> {
    let path = a.value().attr("href").and_then(|h| h.strip_prefix(PREFIX)).unwrap_or_default().to_string();
    let name = a
        .select(&sel("span.name"))
        .next()
        .map(|n| n.text().collect::<String>())
        .unwrap_or_else(|| a.text().collect());
    let name = clean(&name);
    (!name.is_empty()).then_some(MenuLink { name, path })
}

/// Пункт, що кудись веде: заголовок із непорожнім шляхом.
fn link(a: ElementRef) -> Option<MenuLink> {
    heading(a).filter(|l| !l.path.is_empty())
}

/// Безпосередні дочірні елементи `li` з класом `class`, хоч і вкладені в обгортки.
fn items_with_class<'a>(root: ElementRef<'a>, class: &str) -> Vec<ElementRef<'a>> {
    root.select(&sel(&format!("li.{class}"))).collect()
}

fn is_all_items(name: &str) -> bool {
    let n = name.to_lowercase();
    n.starts_with("всі товари") || n.starts_with("усі товари") || n.starts_with("все товары")
}

/// HTML головної сторінки (або лише `<nav class="navigation">`) → розділи меню в порядку сайту.
/// Пункт «Всі товари категорії» пропускаємо: застосунок показує його сам першим рядком.
#[uniffi::export]
pub fn parse_site_menu(html: &str) -> Vec<MenuSection> {
    let doc = Html::parse_document(html);
    let Some(nav) = doc.select(&sel("nav.navigation")).next() else { return Vec::new() };
    let mut sections = Vec::new();
    for top in items_with_class(nav, "level0") {
        let Some(head) = top.select(&sel("a.level0")).next().and_then(link) else { continue };
        let popular = top.select(&sel("a.popular-categories-link")).filter_map(link).collect();
        let mut groups = Vec::new();
        for li in items_with_class(top, "level1") {
            let Some(g) = li.select(&sel(".advancedmenu-link.level1")).next().and_then(heading) else {
                continue;
            };
            if is_all_items(&g.name) {
                continue;
            }
            let items = items_with_class(li, "level2")
                .into_iter()
                .filter_map(|l| l.select(&sel("a.level2")).next().and_then(link))
                .collect();
            groups.push(MenuGroup { name: g.name, path: g.path, items });
        }
        sections.push(MenuSection { name: head.name, path: head.path, popular, groups });
    }
    sections
}

/// Шлях пункту → категорія й фільтри.
/// `konstruktory/f/seriya:lego-ninjago.html` → `konstruktory.html` + `seriya` = [`lego-ninjago`];
/// `a/f/tip_tovara:x;y.html` — кілька значень; `brend:-` (порожнє значення) пропускаємо;
/// `brands/lego` → без категорії: застосунок шукає товари за назвою пункту.
#[uniffi::export]
pub fn menu_target(path: &str) -> MenuTarget {
    let path = path.split(['?', '#']).next().unwrap_or_default().trim_matches('/');
    if path.is_empty() || path.starts_with("brands/") {
        return MenuTarget { category: None, filters: Vec::new() };
    }
    let Some((category, filters)) = path.split_once("/f/") else {
        return MenuTarget { category: Some(path.to_string()), filters: Vec::new() };
    };
    let filters = filters
        .trim_end_matches(".html")
        .split('/')
        .filter_map(|part| {
            let (code, values) = part.split_once(':')?;
            let slugs: Vec<String> =
                values.split(';').filter(|v| !v.is_empty() && *v != "-").map(String::from).collect();
            let code_ok = !code.is_empty()
                && code.chars().all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || c == '_');
            (code_ok && !slugs.is_empty()).then(|| MenuFilter { code: code.to_string(), slugs })
        })
        .collect();
    MenuTarget { category: Some(format!("{category}.html")), filters }
}

/// Слаг значення фільтра так, як його будує сайт: транслітерація, усе інше — дефіси.
pub fn slugify(label: &str) -> String {
    let mut out = String::new();
    for c in label.to_lowercase().chars() {
        let t = match c {
            'а' => "a",
            'б' => "b",
            'в' => "v",
            'г' | 'ґ' => "g",
            'д' => "d",
            'е' | 'ё' | 'є' | 'э' => "e",
            'ж' => "zh",
            'з' => "z",
            'и' | 'і' | 'ї' => "i",
            'й' => "j",
            'к' => "k",
            'л' => "l",
            'м' => "m",
            'н' => "n",
            'о' => "o",
            'п' => "p",
            'р' => "r",
            'с' => "s",
            'т' => "t",
            'у' => "u",
            'ф' => "f",
            'х' => "h",
            'ц' => "c",
            'ч' => "ch",
            'ш' => "sh",
            'щ' => "sch",
            'ы' => "y",
            'ю' => "ju",
            'я' => "ja",
            'ъ' | 'ь' | '\'' | '’' | 'ʼ' => "",
            c if c.is_ascii_alphanumeric() => {
                out.push(c);
                continue;
            }
            _ => "-",
        };
        out.push_str(t);
    }
    normalize_slug(&out)
}

/// `l_o_l_-surprise` і `l-o-l-surprise` — те саме: підкреслення й повтори дефісів зводимо.
fn normalize_slug(s: &str) -> String {
    let mut out = String::new();
    for c in s.chars().map(|c| if c == '_' { '-' } else { c }) {
        if c == '-' && (out.is_empty() || out.ends_with('-')) {
            continue;
        }
        out.push(c);
    }
    out.trim_end_matches('-').to_string()
}

#[uniffi::export]
pub fn build_route_body(url: &str) -> String {
    json!({
        "query": "query($u:String!){route(url:$u){__typename ... on CategoryTree{uid product_count}}}",
        "variables": { "u": url },
    })
    .to_string()
}

#[derive(Deserialize)]
struct Envelope<T> {
    data: Option<T>,
    #[serde(default)]
    errors: Vec<GqlError>,
}

#[derive(Deserialize)]
struct GqlError {
    message: String,
}

#[derive(Deserialize)]
struct RouteData {
    route: Option<RawRoute>,
}

#[derive(Deserialize)]
struct RawRoute {
    uid: Option<String>,
    product_count: Option<u32>,
}

/// Відповідь `route` → категорія; не категорія чи 404 — `None`.
#[uniffi::export]
pub fn parse_route_category(json: &str) -> Result<Option<RouteCategory>, CoreError> {
    let env: Envelope<RouteData> = serde_json::from_str(json)?;
    if env.data.is_none() {
        if let Some(e) = env.errors.first() {
            return Err(CoreError::GraphQl { msg: e.message.clone() });
        }
    }
    Ok(env.data.and_then(|d| d.route).and_then(|r| {
        let uid = r.uid.filter(|u| !u.is_empty())?;
        Some(RouteCategory { uid, count: r.product_count.unwrap_or(0) })
    }))
}

/// Значення фільтрів категорії (aggregations) — щоб знайти id за слагом.
#[uniffi::export]
pub fn build_filter_options_body(category_uid: &str) -> String {
    json!({
        "query": "query($c:String!){products(filter:{category_uid:{eq:$c}},pageSize:1){aggregations{attribute_code options{label value}}}}",
        "variables": { "c": category_uid },
    })
    .to_string()
}

#[derive(Deserialize)]
struct AggData {
    products: Option<AggProducts>,
}

#[derive(Deserialize)]
struct AggProducts {
    #[serde(default)]
    aggregations: Vec<Aggregation>,
}

#[derive(Deserialize)]
struct Aggregation {
    attribute_code: String,
    #[serde(default)]
    options: Vec<AggOption>,
}

#[derive(Deserialize)]
struct AggOption {
    label: Option<String>,
    value: Option<String>,
}

/// Слаги фільтрів → id значень. `jsons` — відповіді aggregations у різних мовах магазину
/// (слаги сайт будує з російських назв, тому першою варто давати відповідь `ru`).
/// Хоч одне значення не знайдено — `None`: тоді застосунок шукає за назвою пункту.
#[uniffi::export]
pub fn resolve_menu_filters(jsons: Vec<String>, filters: Vec<MenuFilter>) -> Option<Vec<ResolvedFilter>> {
    let mut options: Vec<(String, String, String)> = Vec::new(); // (код, слаг, id)
    for j in &jsons {
        let Ok(env) = serde_json::from_str::<Envelope<AggData>>(j) else { continue };
        let Some(p) = env.data.and_then(|d| d.products) else { continue };
        for a in p.aggregations {
            for o in a.options {
                if let (Some(l), Some(v)) = (o.label, o.value) {
                    options.push((a.attribute_code.clone(), slugify(&l), v));
                }
            }
        }
    }
    filters
        .into_iter()
        .map(|f| {
            let values: Option<Vec<String>> = f
                .slugs
                .iter()
                .map(|s| {
                    let want = normalize_slug(s);
                    options.iter().find(|(c, sl, _)| *c == f.code && *sl == want).map(|(_, _, v)| v.clone())
                })
                .collect();
            values.map(|mut values| {
                values.dedup();
                ResolvedFilter { code: f.code, values }
            })
        })
        .collect()
}

/// Товари категорії з фільтрами; `total_count` — для заголовка «Перші 60 з …».
#[uniffi::export]
pub fn build_filtered_products_body(
    category_uid: &str,
    filters: Vec<ResolvedFilter>,
    page_size: u32,
) -> String {
    let mut parts = vec!["category_uid:{eq:$c}".to_string()];
    for f in &filters {
        // Код уже перевірено в menu_target, але запит збираємо рядком — тож ще раз.
        if f.code.is_empty()
            || !f.code.chars().all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || c == '_')
        {
            continue;
        }
        let values: Vec<String> =
            f.values.iter().map(|v| serde_json::Value::String(v.clone()).to_string()).collect();
        parts.push(format!("{}:{{in:[{}]}}", f.code, values.join(",")));
    }
    let query = format!(
        "query($c:String!,$n:Int!){{products(filter:{{{}}},pageSize:$n){{total_count items{{{}}}}}}}",
        parts.join(","),
        crate::graphql::SUMMARY_FIELDS,
    );
    json!({ "query": query, "variables": { "c": category_uid, "n": page_size } }).to_string()
}

#[derive(Deserialize)]
struct TotalData {
    products: Option<TotalProducts>,
}

#[derive(Deserialize)]
struct TotalProducts {
    total_count: Option<u32>,
}

/// `total_count` відповіді на пошук товарів (якщо є).
#[uniffi::export]
pub fn parse_total_count(json: &str) -> Option<u32> {
    serde_json::from_str::<Envelope<TotalData>>(json).ok()?.data?.products?.total_count
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn target_plain_category() {
        let t = menu_target("konstruktory/konstruktory-klassicheskie.html");
        assert_eq!(t.category.as_deref(), Some("konstruktory/konstruktory-klassicheskie.html"));
        assert!(t.filters.is_empty());
    }

    #[test]
    fn target_with_filters() {
        let t = menu_target("rolovi-ta-sjuzhetni-nabori/f/brend:-/torgovaya_marka:limotoy.html");
        assert_eq!(t.category.as_deref(), Some("rolovi-ta-sjuzhetni-nabori.html"));
        assert_eq!(
            t.filters,
            vec![MenuFilter { code: "torgovaya_marka".into(), slugs: vec!["limotoy".into()] }]
        );
        let t = menu_target("a/b/f/tip_tovara:gejmpad;konsol.html");
        assert_eq!(t.category.as_deref(), Some("a/b.html"));
        assert_eq!(t.filters[0].slugs, vec!["gejmpad", "konsol"]);
    }

    #[test]
    fn target_brand_and_junk() {
        assert_eq!(menu_target("brands/lego").category, None);
        assert_eq!(menu_target("").category, None);
        // Код атрибута з лапками в запит не потрапить.
        assert!(menu_target("a/f/x\"y:1.html").filters.is_empty());
    }

    #[test]
    fn slugs_like_site() {
        assert_eq!(slugify("2-4 года"), "2-4-goda");
        assert_eq!(slugify("0-24 месяца"), "0-24-mesjaca");
        assert_eq!(slugify("14 и больше лет"), "14-i-bolshe-let");
        assert_eq!(slugify("LEGO Ninjago"), "lego-ninjago");
        assert_eq!(slugify("L.O.L. Surprise!"), "l-o-l-surprise");
        assert_eq!(normalize_slug("l_o_l_-surprise"), "l-o-l-surprise");
        assert_eq!(slugify("Настольная лампа"), "nastolnaja-lampa");
    }

    #[test]
    fn resolves_filters_from_aggregations() {
        let ru = json!({"data":{"products":{"aggregations":[
            {"attribute_code":"vozrastnaya_gruppa","options":[{"label":"2-4 года","value":"31078"}]},
            {"attribute_code":"tip_tovara","options":[{"label":"Геймпад","value":"1"},{"label":"Консоль","value":"2"}]}
        ]}}}).to_string();
        let ua = json!({"data":{"products":{"aggregations":[
            {"attribute_code":"seriya","options":[{"label":"LEGO Ninjago","value":"6760"}]}
        ]}}})
        .to_string();
        let r = resolve_menu_filters(
            vec![ru.clone(), ua.clone()],
            menu_target("k/f/vozrastnaya_gruppa:2-4-goda.html").filters,
        )
        .unwrap();
        assert_eq!(
            r,
            vec![ResolvedFilter { code: "vozrastnaya_gruppa".into(), values: vec!["31078".into()] }]
        );
        let r = resolve_menu_filters(
            vec![ru.clone(), ua.clone()],
            menu_target("k/f/seriya:lego-ninjago.html").filters,
        )
        .unwrap();
        assert_eq!(r[0].values, vec!["6760"]);
        let r =
            resolve_menu_filters(vec![ru.clone()], menu_target("k/f/tip_tovara:gejmpad;konsol.html").filters)
                .unwrap();
        assert_eq!(r[0].values, vec!["1", "2"]);
        // Немає такого значення або атрибута — None.
        assert!(resolve_menu_filters(
            vec![ru.clone()],
            menu_target("k/f/tip_tovara:gejmpad;nema.html").filters
        )
        .is_none());
        assert!(
            resolve_menu_filters(vec!["<html>".into()], menu_target("k/f/seriya:x.html").filters).is_none()
        );
    }

    #[test]
    fn filtered_body_is_safe_json() {
        let body = build_filtered_products_body(
            "Mjc=",
            vec![ResolvedFilter { code: "seriya".into(), values: vec!["6760".into(), "1\"2".into()] }],
            60,
        );
        let v: serde_json::Value = serde_json::from_str(&body).unwrap();
        let q = v["query"].as_str().unwrap();
        assert!(q.contains(r#"seriya:{in:["6760","1\"2"]}"#), "{q}");
        assert!(q.contains("total_count"));
        assert_eq!(v["variables"]["c"], "Mjc=");
    }

    #[test]
    fn route_and_total() {
        let r = parse_route_category(
            r#"{"data":{"route":{"__typename":"CategoryTree","uid":"MjM0","product_count":1982}}}"#,
        )
        .unwrap();
        assert_eq!(r, Some(RouteCategory { uid: "MjM0".into(), count: 1982 }));
        assert_eq!(parse_route_category(r#"{"data":{"route":null}}"#).unwrap(), None);
        assert!(parse_route_category(r#"{"errors":[{"message":"x"}]}"#).is_err());
        assert_eq!(parse_total_count(r#"{"data":{"products":{"total_count":7,"items":[]}}}"#), Some(7));
        assert_eq!(parse_total_count("{}"), None);
        let b: serde_json::Value = serde_json::from_str(&build_route_body("a.html")).unwrap();
        assert_eq!(b["variables"]["u"], "a.html");
    }

    #[test]
    fn parses_small_menu() {
        let html = r#"<nav class="navigation"><ul>
          <li class="level0"><div><a href="https://chudo-ostriv.com.ua/ua/konstruktory.html" class="advancedmenu-link level0"><span class="name">Конструктори</span></a>
            <div><ul class="popular-categories-list"><li><a class="popular-categories-link" href="https://chudo-ostriv.com.ua/ua/konstruktory/magnitnye.html">
              Магнітні </a></li></ul>
            <ul class="advancedmenu-list">
              <li class="level1 parent"><div><a href="https://chudo-ostriv.com.ua/ua/brands/lego" class="advancedmenu-link level1"><span class="name">Конструктори LEGO</span></a>
                <ul><li class="level2"><a href="https://chudo-ostriv.com.ua/ua/konstruktory/f/seriya:lego-duplo.html" class="advancedmenu-link level2"><span class="name">LEGO Duplo</span></a></li></ul></div></li>
              <li class="level1"><a href="https://chudo-ostriv.com.ua/ua/konstruktory.html" class="advancedmenu-link level1"><span class="name">Всі товари категорії</span></a></li>
            </ul></div></div></li></ul></nav>"#;
        let m = parse_site_menu(html);
        assert_eq!(m.len(), 1);
        assert_eq!(m[0].name, "Конструктори");
        assert_eq!(m[0].path, "konstruktory.html");
        assert_eq!(
            m[0].popular,
            vec![MenuLink { name: "Магнітні".into(), path: "konstruktory/magnitnye.html".into() }]
        );
        assert_eq!(m[0].groups.len(), 1);
        assert_eq!(m[0].groups[0].name, "Конструктори LEGO");
        assert_eq!(m[0].groups[0].items[0].path, "konstruktory/f/seriya:lego-duplo.html");
        assert!(parse_site_menu("<html>нема меню</html>").is_empty());
    }
}
