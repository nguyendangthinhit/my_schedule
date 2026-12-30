# Review: stays on calendar (step 1)

Static review only: no Gradle run, no screenshots seen (shots folder was still empty). Contrast figures are computed from the theme hex values, WCAG formula.
Paths are under `app/src/main/java/com/example/`.

No critical or high issues. Migration, date maths, overlap check and tint geometry read correct.

## Medium

### 1. Dark theme: text on tinted cells drops well below readable
`ui/components/StayVisuals.kt:49` (alpha 0.30), drawn at `ui/screens/CalendarScreen.kt:1584, 1693, 2248`.
Event bars/cards are 30% transparent (`getThemedBgColor`) with category-coloured text, so the stay colour mixes into them.

| Dark theme | Before | With tint |
|---|---|---|
| Red Sunday / holiday day number | 3.9:1 | 2.1-2.9 |
| Today's number (primary) | 4.9:1 | 2.6-3.7 |
| Work event text (7.5-8sp) on sky stay | 2.7:1 | 1.9 |
| Study event text on green stay | 3.0:1 | 2.0 |

Scenario: the user's own week (Que = green, Da Nang = sky, the first two default colours) in dark theme: Work/Study titles in month and week view become hard to read. Light theme also drops, less (work/sky 2.5 -> 2.2).
Fix: put an opaque `colorScheme.surface` under event bars/cards (`MonthEventBar`, week `Surface`, `DayTimelineEventCard`), e.g. `bg.compositeOver(surface)`, which restores the old event contrast exactly; and lower dark alpha (about 0.18) for the day numbers.

### 2. A new place silently inherits another place's colour
`ui/components/StayEditForm.kt:79-83`. `changePlace` sets the colour on a match but never resets it when the name stops matching.
Scenario: "Que" exists (green). Tap its chip then retype "Da Lat", or type "Que ngoai" (passes through "Que"): colour stays green and is saved. Two places look identical, and a moving day between them shows no split. Same when renaming one of two "Que" stays.
Fix: keep a `colorPicked` flag set by `ColorRow`; while false, use `color = StayCalendar.colorFor(name, stays)` on every change (when editing, exclude the edited stay or fall back to its colour).

### 3. Month legend omits places that are visibly tinted
`ui/screens/CalendarScreen.kt:462-470`. The grid always shows 42 cells, including adjacent-month days, which are tinted; `visibleDates` returns only day 1 to end of month.
Scenario: the user's data, January 2027: 28-31 Dec are the leading cells, tinted green, but the legend lists only Da Nang. If all visible stays are in adjacent cells, the legend says "Them noi o de to mau lich" while cells are tinted.
Fix: MONTH -> `start = day1.minusDays(dayOfWeek - 1)`, `end = start.plusDays(41)`.

## Low

### 4. Any stay segment removes the whole selected/today/holiday fill
`ui/screens/CalendarScreen.kt:2250-2252`. Scenario: a stay starting 20:00 tints 1/6 of the cell, yet the other 5/6 lose the selected or today fill too. Selected/today keep their border and holidays keep the red text/bar, so the cue is weaker, not gone; the holiday border (0.5dp, 40% red) is nearly invisible on a tint.
Fix: drop the `staySegments.isNotEmpty()` branch only for partial days, or keep a light selected fill over the tint.

### 5. Form dates show no year
`ui/components/StayEditForm.kt:160` uses `formatWidgetMicroMiniDate` ("T2, 28/12"). Late-December entries cross the year; picking the wrong year gives "Luc roi di phai sau luc den" with nothing on screen explaining why, or saves a one-year stay unnoticed. Fix: show dd/MM/yyyy.

## Before commit
- `app/src/test/java/com/example/TmpStayShotsTest.kt` appeared during this review: a temporary screenshot test with a hard-coded scratchpad path. Remove it.
- `app/schemas/com.example.data.AppDatabase/9.json` is untracked and must be committed with the change.

## Checked, no problem found
- AutoMigration 8->9 only adds `stays`; 9.json matches the entity; no destructive fallback; test starts from the real v8 schema with data.
- Half-open ranges, "het ngay" stored as next midnight and shown back correctly, year crossing, moving-day split, a chosen end time of 00:00.
- Overlap check and recolour share one transaction; soft-deleted rows are excluded.
- Timeline tint has the same origin and hour height as event cards (64dp day, 48dp week) and clamps to 5-24h.
- Week header: selected day stays opaque primary over the tint.
- No existing test calls `CalendarScreen`, so the new `MyApplication` cast in its default parameter breaks none.

## Unresolved questions
- None.
