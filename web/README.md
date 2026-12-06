# Dayrise web

The web app: sign in with Google and see, tick off and edit the same habits as the phone. It is React + Vite,
built into `dist/` and served by the backend Worker on the same origin as the API (see `../backend`).

```sh
npm install
npm run dev        # http://localhost:5173, with /v1 proxied to the backend on :8787
npm run build      # typecheck and build into dist/
```

For the API, run the backend locally in another terminal (`npm run jwks-mirror` and `npm run dev:mirror` in
`../backend`; the README there explains why the key mirror is needed). Google sign-in only works on origins
listed on the OAuth client, which include `http://localhost:5173`.

Layout: a sidebar (live sky, navigation, account), the page, and a habit panel that opens beside it on wide
screens and over it on narrower ones. The editor is a dialog. Below 860px the sidebar becomes a tab bar. Press `?`
in the app for keyboard shortcuts.

How it fits together:

- `src/logic.ts` is a port of the phone's `HabitLogic.kt`, so streaks and progress match on every device.
- `src/store.ts` holds the account's records, applies edits at once, uploads them and pulls changes every
  30 seconds and whenever the tab comes back into focus. Edits not yet uploaded survive a closed tab.
- `src/actions.ts` writes records in the shapes the phone uses (`data/account/AccountApi.kt`).
- `public/_headers` sets the security headers, including the CSP that allows Google sign-in and Google Fonts.

Reminders, widgets and Health Connect stay on the phone; health-linked habits are read-only here.
