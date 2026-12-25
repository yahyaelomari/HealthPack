# 22. Three languages, and Arabic when nobody chose

**Context.** The clinic is in Morocco. Patients read Arabic or French, doctors mostly French, and whoever looks at this project may read only English. Arabic runs from right to left, so it changes the page and not only its words.

**Decision.** Every page exists in Arabic, French and English. Whoever hasn't chosen gets Arabic.

- **The choice is a cookie, not a part of the address.** A link that a doctor sends a colleague opens in the colleague's language, and no address of the app changed. The switch is a form, so it works before the scripts run.
- **The browser's language isn't asked.** Many computers in Morocco are set to French or English because they were sold that way. One default for everybody is easier to explain than a guess, and the switch is on every page.
- **The words are plain files**, `src/words/<language>/<area>.json`, read by `use-intl`. It knows plurals (Arabic has six forms) and has types, so a key that doesn't exist fails the check. A test compares the three languages: the same keys, the same placeholders.
- **Styles know no left and right**, only the beginning and the end of a line. The same CSS serves both directions. Numbers, units, scales, charts and codes keep running from left to right, because laboratories write them that way in Arabic too.
- **Services keep speaking English.** What they say when they refuse something is translated in the web app, sentence by sentence. A test reads the services' code and fails when a translated sentence is no longer in it. A sentence that the app doesn't know appears below a general one in the reader's language, marked as the system's own words.
- **The login page belongs to it.** Keycloak has a theme with the same look, and the app tells it the language with each login (`ui_locales`).

**Consequences.**
- Every new text has to be written three times, or the check fails.
- Search engines and shared links know only one address for three languages. That is fine for an app behind a login.
- What people type is never translated, and neither are the names of drugs and diagnoses: they come from RxNorm and ICD-10 in English.
- E-mails, text messages, push messages and PDFs are still English. The services that make them don't know a patient's language yet: it would become a field of the patient, set by the switch.

**Not chosen.** `next-intl`, which is built on the same `use-intl`, mostly adds languages in addresses and a build plugin, and neither is needed here. A translation service at run time would send pages with patient data to somebody else.
