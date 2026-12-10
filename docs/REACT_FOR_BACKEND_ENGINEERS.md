# React for backend engineers - every interview concept, mapped to BookKaro code

> Written for a Java/Spring developer. Each concept: **what it is (in Spring terms when possible) → where it is in
> BookKaro → why we used it there → the interview question**. Code is under `frontend/src/`.

## 0. The mental model in 60 seconds

| Spring world | React world |
|---|---|
| a Thymeleaf template rendered on the server | a **component**: a JavaScript function that returns UI (JSX) and runs in the browser |
| method parameters | **props** - read-only input from the parent |
| fields of a session-scoped bean | **state** (`useState`) - data the component owns; changing it re-renders |
| `@Autowired` a bean from the context | **Context** + `useContext` |
| an AOP aspect / servlet filter around a controller | a **Higher-Order Component** or a wrapper component |
| a reusable `@Service` with shared logic | a **custom hook** (`useSomething`) |
| `@Cacheable` + a REST client | **TanStack Query** (`useQuery`) |
| `DispatcherServlet` mapping URLs to controllers | **React Router** mapping URLs to page components |

**Rendering rule:** when state or props change, React calls your component function again and updates only the DOM
that actually changed (comparing old and new output = **reconciliation**, using the "virtual DOM").
Everything below is about controlling *what* re-renders, *when*, and *where data lives*.

## 1. Folder structure (feature folders)

```
src/
├── main.jsx               start: providers (Query cache, Auth, City, Toasts) + router
├── app/                   router.jsx (URL -> page), Layout.jsx (header/footer)
├── features/<area>/       everything for one business area: pages + components + api.js (HTTP + React Query)
│   booking/ payment/ movies/ auth/ admin/ assistant/ help/ ...
└── shared/                reusable: api/ (axios + query client), components/ (ui, ErrorBoundary, Toaster),
                           hooks/ (useCountdown, useLocalStorage), hoc/ (withAuth, withErrorBoundary), utils/
```

Same idea as packages per business capability on the backend: you find everything about "booking" in one folder.

## 2. Components, props, JSX

```jsx
// features/movies/MovieCard.jsx (simplified)
export function MovieCard({ movie }) {                 // props destructured
  return <Link to={`/movies/${movie.id}`}>{movie.title}</Link>
}
```
- Components are **pure functions of props + state**: same input → same UI. No side effects while rendering.
- **Lists need `key`**: `{seats.map(seat => <Seat key={seat.id} ... />)}` - the key tells React which item is which
  between renders. Use a stable id, **not the array index** (reordering would mix up state).
- Interview: *"Props vs state?"* Props come from the parent and are read-only; state is owned and changed by the component.

## 3. State: `useState`, `useReducer`, `useRef`

| Hook | Use it for | BookKaro |
|---|---|---|
| `useState` | simple values | `SeatSelectionPage`: `coupon`, `appliedCoupon`; forms in `AuthPages` |
| `useReducer` | state with rules / many transitions | seat selection: `seatSelectionReducer(state, action)` in `booking/seatSelection.js` |
| `useRef` | a value that survives renders **without** causing a re-render | the Idempotency-Key per "Proceed" click in `SeatSelectionPage` |

`useReducer` is the one backend people love: a **pure function** `(state, action) → newState`, like an event-sourced
aggregate. Rules ("max 10 seats", "drop seats someone else took") live outside React and are unit-tested without a
browser (`seatSelection.test.js`).

**Never mutate state** (`state.seatIds.push(id)` ❌) - create a new object (`[...state.seatIds, id]` ✅). React
compares references to see that something changed.

## 4. Side effects: `useEffect` (and its cleanup)

Rendering must be pure; talking to the outside world (timers, subscriptions, `localStorage`) goes into `useEffect`.

```js
// shared/hooks/useCountdown.js - the seat-hold timer on the checkout page
useEffect(() => {
  const id = setInterval(() => setNow(Date.now()), 1000)
  return () => clearInterval(id)            // CLEANUP: runs when the component leaves the screen
}, [target])                               // DEPENDENCIES: re-run only when target changes
```
- Forgetting the cleanup = memory leak / timers running for pages you left.
- Missing dependencies = stale values (the ESLint `react-hooks` rule in this repo catches it).
- Interview: *"Why does my effect run twice in development?"* `<StrictMode>` (see `main.jsx`) mounts, unmounts and
  re-mounts components in dev to expose missing cleanups.
- **Don't fetch data in useEffect by hand** - use React Query (section 8).

## 5. Custom hooks - reusable logic

A function whose name starts with `use` and calls other hooks. Like extracting a `@Service`.

| Hook | What it hides |
|---|---|
| `useCountdown(instant)` | timer + cleanup → seconds left |
| `useLocalStorage(key, initial)` | state that survives reloads (the selected city) |
| `useAuth()`, `useCity()`, `useToast()` | reading a context |
| `useSeatMap`, `useHoldSeats`, ... (`features/*/api.js`) | React Query calls with keys, polling, invalidation |

Rules of hooks: call them at the **top level** of a component or hook, never inside `if`/loops (React identifies
hooks by call order).

## 6. Context - global-ish state without prop drilling

Passing `user` through 6 levels of components that don't need it = **prop drilling**. Context makes a value
available to the whole subtree:

```jsx
// features/auth/AuthContext.jsx
const AuthContext = createContext(null)
export function AuthProvider({ children }) { ...; return <AuthContext.Provider value={value}>{children}</AuthContext.Provider> }
export const useAuth = () => useContext(AuthContext)
// anywhere: const { user, isAdmin, signOut } = useAuth()
```
BookKaro contexts: **Auth** (who is signed in), **City** (selected city), **Toast** (show a message).
Caveat: every consumer re-renders when the context value changes → keep the value stable with `useMemo`/`useCallback`
(AuthContext does) and keep contexts small. Context is for app-wide, rarely-changing data - **server data belongs in
React Query**, not in context. (Redux / Zustand are the heavier alternatives; we don't need them.)

## 7. Performance: `React.memo`, `useMemo`, `useCallback`

They solve the same problem: avoid re-doing work on every render.

| Tool | Memoizes | BookKaro example |
|---|---|---|
| `React.memo(Component)` | a component's output - skip re-render if props are equal | `Seat` in `booking/SeatMap.jsx`: 200+ seats, one click re-renders ONE seat |
| `useMemo(fn, deps)` | a computed value | `SeatMap`: grouping rows by category, building a `Set` of selected ids |
| `useCallback(fn, deps)` | a function's identity | `SeatSelectionPage`: `toggleSeat` - so memoized seats get the same prop |

The three work **together**: `memo(Seat)` is useless if the parent passes a new arrow function `onToggle={(s) => ...}`
on every render (new object → props "changed"). Hence `useCallback`.

Interview answer: *"I don't memoize by default - it costs memory and complexity. I measure (React DevTools Profiler),
then memo the expensive or very repeated parts, like the 200-button seat map that refreshes every 10 seconds."*
(React 19's optional **React Compiler** can add this memoization automatically.)

## 8. Server state with TanStack Query (React Query)

The biggest simplification in modern React. Server data is a **cache**, not component state:

```js
// features/booking/api.js
export const useSeatMap = (showId) =>
  useQuery({ queryKey: ['seat-map', showId], queryFn: () => get(`/seat-maps/${showId}`), refetchInterval: 10_000 })
// in a component:  const { data, isLoading, error, refetch } = useSeatMap(showId)
```
You get caching, deduplication (two components asking for the same key = one request), background refetch,
retries (only on 5xx - see `shared/api/queryClient.js`), and loading/error states. Writes are `useMutation`, followed
by `invalidateQueries` so lists refresh. `keys` in `queryClient.js` keeps cache keys in one place.

## 9. Higher-Order Components (HOC)

A function that takes a component and returns a new, enhanced component - the **Decorator** pattern.

```jsx
// shared/hoc/withAuth.jsx
export function withAuth(Component, { admin = false } = {}) {
  function Protected(props) {
    return <RequireAuth admin={admin}><Component {...props} /></RequireAuth>
  }
  Protected.displayName = `withAuth(${Component.name})`
  return Protected
}
// app/router.jsx
const ProtectedAdmin = withAuth(AdminPage, { admin: true })
```
Also `withErrorBoundary(AssistantWidget)` in `app/Layout.jsx`: if the chat widget crashes, it disappears instead of
breaking the page. (Tested in `shared/hoc/withErrorBoundary.test.jsx`.)

Interview: *"HOC vs hooks vs wrapper components?"* Hooks share **logic** (and are the modern default); wrapper
components (`<RequireAuth>`) and HOCs share **rendering around** something. HOC downsides: "wrapper hell" in DevTools,
props name clashes, harder typing - so we use them sparingly. Rules: don't create HOCs inside a render (new component
type every render = state lost), pass all props through, set `displayName`.

## 10. Error Boundaries

`shared/components/ErrorBoundary.jsx` - a **class** component (no hook equivalent yet) with
`getDerivedStateFromError` + `componentDidCatch`. A try/catch for rendering: a crash shows a fallback instead of a
white page. Used around the whole app (`main.jsx`) and around the assistant (HOC above).
It does NOT catch errors in event handlers, async code or effects - those are handled with try/catch and React
Query's `error` state.

## 11. Code splitting: `React.lazy` + `Suspense`

```jsx
const AdminPage = lazy(() => import('../features/admin/AdminPage').then(m => ({ default: m.AdminPage })))
<Suspense fallback={<Spinner />}><AdminPage /></Suspense>
```
The admin console and the help page are separate JS files (see `npm run build` output: `AdminPage-*.js`,
`HelpPage-*.js`) downloaded only when opened - customers never download admin code.

## 12. Portals

`createPortal(children, document.body)` renders somewhere else **in the DOM** while staying in the same place **in the
React tree** (context and events still work). `shared/components/Toaster.jsx` renders toasts into `<body>` so a
parent's `overflow: hidden` or `z-index` can never hide them. Typical uses: modals, toasts, tooltips.

## 13. Forms: controlled vs uncontrolled

- **Controlled** (BookKaro): the input's value lives in React state - `value={query} onChange={e => setQuery(e.target.value)}`
  (`search/SearchBar.jsx`, `AuthPages.jsx`). Easy validation and instant feedback.
- **Uncontrolled**: the DOM keeps the value, read it with a `ref` or `FormData` on submit. Less code for big forms
  (libraries like React Hook Form use this for performance).

## 14. Refs and the DOM

`useRef` gives a mutable box: either a DOM element (`<input ref={inputRef}>` → `inputRef.current.focus()`) or any value
that must survive renders without re-rendering (our Idempotency-Key). In React 19, `ref` is a normal prop for function
components - `forwardRef` is no longer needed (you will still see it in older code).

## 15. Routing and protected routes

`app/router.jsx` maps URLs to pages (`createBrowserRouter`). `useParams()` reads `:showId`, `useNavigate()` moves
programmatically, `<Navigate>` redirects while rendering. Protected pages use `withAuth` / `RequireAuth`: anonymous
→ `/login` (remembering where you came from), customer on an admin page → home.
**Security note:** the UI check is only for UX - the real check is the backend (every service verifies the JWT).

## 16. Talking to the backend

`shared/api/http.js` (axios): base URL `/api/v1`, adds `Authorization: Bearer <jwt>`, turns the backend's problem
JSON into `error.code` (the UI switches on codes like `SEATS_UNAVAILABLE`, never on message text), and calls
`signOut` on 401. One origin: in Docker the **API gateway** serves both the app and `/api`; in `npm run dev`, Vite's
proxy does it (`vite.config.js`). So no CORS configuration anywhere.

**Live updates** come over a Server-Sent Events stream: `features/notifications/useNotificationStream.js` is a custom
hook whose `useEffect` opens a `fetch` stream and whose **cleanup aborts it** (logout / unmount), and on each event it
calls `queryClient.invalidateQueries` so TanStack Query refetches the bell. Details: [REALTIME_NOTIFICATIONS.md](REALTIME_NOTIFICATIONS.md).

## 17. Testing

Vitest + Testing Library: pure logic first (`seatSelection.test.js`, `format.test.js`), then components
(`withErrorBoundary.test.jsx`). Test what the user sees (`screen.getByText`), not implementation details.
`npm test`, `npm run lint`, `npm run build` all run in CI.

## 18. Quick-fire interview questions

| Question | Short answer |
|---|---|
| Virtual DOM / reconciliation? | React builds a new element tree each render, diffs it with the old one, applies the minimal DOM changes; keys identify list items. |
| Why can't I mutate state? | React detects changes by reference; mutation = no re-render (or stale UI). |
| `useEffect` vs `useLayoutEffect`? | `useLayoutEffect` runs before the browser paints (measure layout); default to `useEffect`. |
| `useMemo` vs `useCallback`? | `useCallback(fn)` = `useMemo(() => fn)`; one memoizes a value, the other a function identity. |
| When does a component re-render? | its state changes, its parent re-renders (unless memo + equal props), or a context it uses changes. |
| Lifting state up? | move state to the closest common parent so siblings share it (`SeatSelectionPage` owns the selection; `SeatMap` only displays it). |
| Where do you keep JWTs? | here: localStorage (simple); more secure: httpOnly cookie (not readable by JS → safer from XSS). |
| How do you avoid prop drilling? | context for app-wide values, composition (`children`), React Query for server data. |
| What did React 19 change? | Actions + `useActionState` for forms, `use()` for promises/context, `ref` as a prop, optional React Compiler. |
