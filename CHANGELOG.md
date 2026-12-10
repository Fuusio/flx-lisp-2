# Changelog

All notable changes to the FLX Lisp library are documented in this file. The project follows
[Semantic Versioning](https://semver.org/).

## [2.0.5] - 2026-12-10

### Fixed

- Deadlocks in `FlxVM.reset()` (paused threads are now notified under `pauseLock`) and the demo
  app's `LocalFlxRuntime.reset()` (stops a running VM before acquiring the session lock).
- `NullPointerException` when evaluating loops/macros without a `FlxVM` attached (e.g.
  `Flx.eval(...)`), calling `Ctx.onException()` on a plain root context, or calling `Flx.reset()`
  before initialization.
- `ObjectMethod` tail recursion (`recur`) now checks `vm.canContinue()` and preloads
  `StackDepthExceededException`.
- `ImmutableArray.isArrayOf()` now uses `javaObjectType` so primitive typed-array checks and
  `ImmutableMap.toBundle()` work with boxed elements.
- `SignatureSpec` now enforces the upper argument count bound for `ArgModifier.OPTIONAL`.
- `switch` even-argument out-of-bounds access, `for` negative/zero step handling, `forEach`
  outer-scope sequence evaluation, `range` `Long` overflow / infinite-loop edge cases, `groupBy`
  `Int`/`Long` key normalization, `jsonGet` nested-path premature returns, `ImmutableMap.toJson()`
  invalid-value reporting, and `Evaluator.eval()` non-callable head return value.
- Parser edge cases: EOF comments no longer suppress unclosed-form errors, trailing Unicode
  whitespace no longer throws `IllegalStateException`, `BaseIntegerToken` handles uppercase digits
  in bases > 11 and negative base literals, `HexadecimalToken` validates `0x`/`-0x` prefixes, and
  `RegexToken` validates syntax at parse time and supports escaped quotes.
- Observable and timer thread-safety/lifecycle issues (`@Volatile executionState`, daemon timer
  threads, `initialDelay` handling, `Handler` callback cleanup on stop, and not disposing the whole
  VM when stopping one observable).
- Thread-safety and memory leaks in `FormTrace` (atomic `WeakReference` entry), `Logger` (bounded
  synchronized buffer with snapshot `getEntries()`), `Flx` symbol interning, `ParsedForm`, and
  `ObjectInstance` own-scope property lookups.

### Changed

- Hot-path performance improvements: lock-free `FlxVM.canContinue()` fast path when not paused,
  single-walk `Ctx.getOrDefault()` for built-in symbols, allocation-free slot updates in
  `Ctx.set()`, 128-entry ASCII lookup array in `TokenChar`, O(1) `CoreType.resolveType()`,
  O(1) keyword fast path in `resolveMapKey()`, batched `ImmutableMap.dissoc()`, and entry-based
  `ImmutableMap` conversions.

## [2.0.4] - 2026-12-07

### Added

- Support for recovering a `FlxVM` session after script cancellation: calling `vm.start()` on a
  stopped VM transitions it back to `STARTED` while preserving existing session bindings, without
  recreating the interpreter.
- Complete FLX Lisp language and standard library reference documentation
  (`docs/reference/flx-reference.md`) and a script cancellation and recovery example in `README.md`.

### Fixed

- `FlxRepl` now checks `vm.canContinue()` between top-level forms so remaining forms do not run
  after `vm.stop()`.
- Tail-recursive `recur` calls in `DefinedFunction` now check `vm.canContinue()` so infinite
  tail-recursive functions stop cleanly on `vm.stop()`.
- Synchronized `FlxVM` state transitions on `pauseLock` and snapshotted observers before notifying.

## [2.0.3] - 2026-11-11

### Fixed

- A function or parameter that a program defines with the name of a built-in function, such as
  `(fun sum [a b] (+ a b))` or a parameter called `min`, is now called instead of the built-in.
  Calls written before the definition reach it too, and a parameter shadows the built-in only
  inside its own function. Built-ins work as before when nothing shadows them.

## [2.0.2] - 2026-11-11

First public release on Maven Central as `org.fuusio.flx:flx`.

- FLX Lisp parser, evaluator and virtual machine (`FlxVM`) for Kotlin and Android.
- About 350 built-in functions and 44 macros: arithmetic and math, strings, collections and
  sequences, maps, JSON, dates, random numbers, logging, timers and observables.
- Functions, closures, `loop`/`recur`, threading macros, `try`/`catch` and objects.
- No reflection: FLX programs cannot load classes or call Java methods that FLX does not define.

[2.0.5]: https://github.com/Fuusio/flx-lisp-2/releases/tag/v2.0.5
[2.0.4]: https://github.com/Fuusio/flx-lisp-2/releases/tag/v2.0.4
[2.0.3]: https://github.com/Fuusio/flx-lisp-2/releases/tag/v2.0.3
[2.0.2]: https://github.com/Fuusio/flx-lisp-2/releases/tag/v2.0.2
