#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum CoreError {
    #[error("некорректный JSON: {msg}")]
    BadJson { msg: String },
    #[error("ошибка GraphQL: {msg}")]
    GraphQl { msg: String },
    #[error("товар не найден")]
    NotFound,
    /// Звіт 1С: повідомлення українською — показуємо як є.
    #[error("{msg}")]
    Stock { msg: String },
}

impl From<serde_json::Error> for CoreError {
    fn from(e: serde_json::Error) -> Self {
        CoreError::BadJson { msg: e.to_string() }
    }
}
