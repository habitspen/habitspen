# Navigation 3 with an app-owned back stack, and one-way screen state

The Flutter shell keeps 5 tabs alive and lets the finger swipe between them; pages slide over a tab with "Back to …" labels; editors are sheets with a guarded swipe-down and a *Discard unsaved changes?* question; Back returns to Today before leaving; predictive back works; notification taps open a routine or a Habit page after unlock ([01 §6](../01-charter-and-parity.md#6-parity-inventory) SH-02…SH-04, SH-15). Feature modules must not see each other ([02 §4](../02-system-architecture.md#4-module-dependency-allowlist)). Android may also close the app in the background and recreate it later. We chose Navigation 3 with the back stack owned by `:app`, tabs inside one root entry, and a single `StateFlow` + event contract for every screen.

Library status checked 20 Dec 2026: `androidx.navigation3` 1.2.1 stable (4 Nov 2026).

## Decision

1. **Navigation 3.** The back stack is a list of `NavKey`s owned by `:app` (`rememberNavBackStack`) and drawn by one `NavDisplay`.
2. **Keys are typed and belong to their feature.** Each feature's `navigation` package declares `@Serializable sealed interface <Feature>Key : NavKey` with its page keys (for example `HabitPageKey(habit: HabitId, from: BackLabel)`) and one entries function that registers its pages with the entry-provider DSL. Features never push another feature's key: they call lambdas (`onOpenHabit(id)`) that `:app` turns into keys.
3. **Tabs are not back-stack entries.** The stack's root is `HomeKey`, whose entry is `:app`'s 5-tab shell: a pager that follows the finger, the selected tab saved, and each tab's state held in a `SaveableStateHolder` keyed by tab, so scroll positions and tab ViewModels (scoped to the Home entry, one key per tab) survive switching. Back on any tab but Today selects Today (SH-04).
4. **Pages and sheets are entries.** Pushed pages (Habit page, Settings sub-pages, account screens) are ordinary entries. The habit editor, routine editor and journal writer are entries drawn by a sheet scene strategy (an overlay scene using the design system's guarded sheet), so Back, predictive back, swipe-down and tapping outside all go through one path that the *Discard unsaved changes?* guard (E-06) intercepts. Short confirmations are screen state, not entries.
5. **ViewModels and saved state live with their entry** through the saveable-state and ViewModel-store entry decorators (`lifecycle-viewmodel-navigation3`): a ViewModel lives exactly as long as its entry, and popping clears it.
6. **Transitions come from `HpMotion`** for push, pop and predictive pop (320 ms forward and 280 ms back, the Liquid Glass variant, 120 ms fades under Reduce motion, none under Remove animations); `enableOnBackInvokedCallback="true"` stays.
7. **After Android closes the app in the background** (choice C6 in [02 §9](../02-system-architecture.md#9-choices-told--open-questions)) the back stack, the selected tab and the drafts in `SavedStateHandle` come back. On restore `:app` drops keys whose record no longer exists (a habit deleted on the web meanwhile) and resets Today's picked day if the date changed (T-20). With App Lock on, the lock screen covers the restored pages until unlocked.
8. **Notification taps** (`routine:<id>`, `habit:<id>`, and the payload of notifications Flutter posted before the update, whose format the upgrade spec checks) are parsed in `MainActivity` into a sealed `AppLink` and acted on after unlock: Today on that routine, or `HabitPageKey`.
9. **Screen state flows one way** ([02b §3.3](../02b-coding-standards-and-slop-ban.md#33-screen-state)): `state: StateFlow<UiState>` derived from `HabitStore.state`, `onEvent(event)`, one-off outcomes as state, navigation only in `Screen` composables through lambdas.
10. **Keys are saved without reflection**: `:app` builds one `SerializersModule` that registers every feature's sealed key hierarchy.

## Considered Options

- **Navigation Compose 2.x with typed routes.** Its `NavController` owns a hidden back stack; 5 swipeable tabs need nested graphs and multiple-back-stack save and restore flags; sheets need Material destinations or another library. Navigation 3 makes the stack our own state, which suits a custom shell.
- **A hand-made back stack** (`SnapshotStateList` and `AnimatedContent`). Navigation 3 is exactly that, plus official predictive back, entry-scoped ViewModels and saved state, which we would otherwise write and test ourselves.
- **Tabs as back-stack entries.** Every tab change would push or pop, Back would walk through tab history (Flutter goes straight to Today), and swiping between tabs would fight the stack.
- **An MVI framework** (Orbit, Mavericks, Circuit). A library for what `StateFlow` and `onEvent` do in a few lines per screen; Circuit would also replace our navigation and wiring.
- **UI events through `Channel` or `SharedFlow`.** An event sent while nothing collects (during a rotation, or with the app in the background) is lost or delivered twice; a state field survives and is easy to test.

## Consequences

- `:app` holds the map from callbacks to keys, one file that grows with each page.
- A feature's public surface is its keys, its entries function and its tab composable (HP01).
- Reopening on the same page after Android closed the app differs from Flutter `4.1.0+42`, which restarts on Today; told to the owner as C6.
- Saved state shares Android's ~1 MB limit, so it holds drafts only, never records. The largest is the journal writer's 50,000-character body, about 100 KB.

## Checks

| Invariant | Check |
|---|---|
| Typed keys only; Navigation 2 absent | G5, F12 |
| Every key can be restored | JVM test in `:app`: for each `<Feature>Key`, walk its sealed subclasses (`kotlin-reflect`, test scope only) and assert the app's `SerializersModule` resolves each serial name; a sample back stack round-trips |
| Saved state stays small | Robolectric test: Home, a Habit page and a journal writer holding a 50,000-character draft save under 512 KB |
| Restored after the process is killed | device test: open an editor, type, leave, `adb shell am kill com.habitspen.app`, return: same page and text; with App Lock on, the lock screen first |
| Back goes to Today first; predictive back; the discard guard | Compose UI tests in `:app` and `:feature:tiles` |
| One ViewModel shape, stable state | HP12, G6 |
| No UI events through channels | HP10 |
| Features never meet | G5, HP01 |
