# ЧудоСкан — заметки для работы

<a id="top"></a>

**Содержание** (нажми на пункт, чтобы перейти; внутри раздела нажми на заголовок, чтобы раскрыть или свернуть):

1. [🔗 Ссылки](#links)
2. [🔴 ГЛАВНАЯ ПРОБЛЕМА: на iPhone не нажимаются телефон и пароль](#iphone-input)
3. [⬅ Кнопка «Назад» в веб-версии](#back)

---

<a id="links"></a>
<details open>
<summary><b>1. 🔗 Ссылки</b></summary>

- **Админка (залишки, звіт 1С):** https://nikifor3663636.github.io/chudoskan/stock/
  - в коде: `ADMIN_URL` в `shared/src/commonMain/kotlin/ua/chudo/shared/ui/Screens.kt`
  - вход: тот же номер и пароль, что в приложении; загружать .xlsx могут только админы залишків
- **Веб-версия приложения:** https://nikifor3663636.github.io/chudoskan/app/
- **Веб-версия на Cloudflare:** https://chudoskan.pages.dev
- **Презентация:** https://nikifor3663636.github.io/chudoskan/prezentaciya/

[⬅ Назад](#top)
</details>

---

<a id="iphone-input"></a>
<details open>
<summary><b>2. 🔴 ГЛАВНАЯ ПРОБЛЕМА: на iPhone не нажимаются телефон и пароль</b></summary>

### Что происходит
- Открываешь https://nikifor3663636.github.io/chudoskan/app/ на iPhone.
- Нажимаешь на поле **«Телефон»** или **«Пароль»**.
- Поле **не реагирует**, **клавиатура не появляется**.
- Войти в приложение с iPhone из-за этого нельзя.

<details>
<summary><b>Где это в коде</b></summary>

- Веб-версия: Compose Multiplatform (Kotlin/Wasm), всё рисуется на canvas.
- Обход для клавиатуры iOS: `shared/src/wasmJsMain/resources/keyboard.js`.
  В момент касания поля он ставит фокус в невидимое `<input>`, а потом фокус забирает Compose.
- Поля сообщают скрипту свои координаты через `Modifier.keyboardTarget()`
  (`shared/src/wasmJsMain/kotlin/ua/chudo/shared/Platform.wasmJs.kt`).
- Поля входа: `shared/src/commonMain/kotlin/ua/chudo/shared/ui/AuthParts.kt` (телефон и пароль).
- Кэш: `shared/src/wasmJsMain/resources/sw.js` кэширует `keyboard.js` и приложение.

[⬅ Назад](#iphone-input)
</details>

<details>
<summary><b>Возможные причины</b></summary>

1. **Старая версия в кэше** (service worker): у пользователей может быть версия без исправления.
2. **iOS прячет клавиатуру**, когда Compose забирает фокус из невидимого поля в своё скрытое поле.
3. **Координаты не совпадают**: отступы безопасной зоны у `#app` или прокрутка, поэтому скрипт считает, что касание было мимо поля.

[⬅ Назад](#iphone-input)
</details>

<details>
<summary><b>Как исправить (план)</b></summary>

1. Положить поверх полей телефона и пароля **настоящие HTML-поля**
   (`<input type="tel">` и `<input type="password">`) и передавать текст в Compose.
   Так клавиатура iOS откроется гарантированно.
2. После выкладки сменить версию кэша в `sw.js`, чтобы iPhone скачал новую версию.
3. Проверить на настоящем iPhone: в Safari и с экрана «Додому».

[⬅ Назад](#iphone-input)
</details>

<details>
<summary><b>Как проверить, что дело не в кэше</b></summary>

1. iPhone → **Настройки → Safari → Дополнительно → Данные сайтов**.
2. Найти `nikifor3663636.github.io` и удалить.
3. Открыть ссылку заново и нажать на поле «Телефон».

[⬅ Назад](#iphone-input)
</details>

[⬅ Назад к содержанию](#top)
</details>

---

<a id="back"></a>
<details>
<summary><b>3. ⬅ Кнопка «Назад» в веб-версии</b></summary>

- На iPhone нет системной кнопки «Назад», как на Android, поэтому в приложении есть своя:
  - стрелка ⬅ в шапке экрана: `TopBar(title, onBack = ...)` в `Screens.kt`;
  - кнопка/жест «Назад» браузера: `SystemBack` в `Platform.wasmJs.kt` (через `history.pushState` / `popstate`).
- На каждом вложенном экране должна быть стрелка ⬅ в шапке.

[⬅ Назад к содержанию](#top)
</details>
