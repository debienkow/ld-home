# WombiCoon auf der Pixel Watch

Eigene Uhr-App (`de.dennis.wombicoon.uhr`), spricht direkt mit Firebase. Zweig `uhr`; ein Push auf `main` würde die Web-App neu veröffentlichen.

- `Logic.kt`: Rechen- und Textlogik wie in `src/finlogic.js`, `src/evlogic.js`, `src/shopping.js`; `Catalog.kt` aus `src/catalog.js`.
- `Repo.kt`: Lesen und Schreiben. Dieselben Felder wie `src/store.js`; Änderungen dort hier nachziehen.
- Lesekontingent (kostenloser Tarif): Einkauf nur offene Artikel, Termine höchstens 40 (offene Ansicht 200), Finanzen über Kennzahlen (`Print`), neu geladen wird nur bei Änderungen.
- `App.kt`: stündliche Prüfung auf neue Einladungen mit „Zusagen“/„Absagen“.
- Prüfung: Push auf `uhr` baut die App und bedient sie auf einer virtuellen Uhr gegen die lokale Firebase-Nachbildung mit `Quellen/firestore.rules` (`test/szenen.py`). Bilder und APK liegen danach im Zweig `uhr-ergebnis`.
