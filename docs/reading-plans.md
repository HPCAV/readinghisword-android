# Reading plans (Phase 4)

Code: `app/src/main/kotlin/com/readinghisword/app/plan/` (model, status math, reminders) and
`ui/today/` (Today, series plan, plan setup, M'Cheyne).

## Stored data

Everything lives in the reader's own data (`UserDataStore`), so Export/Import carries it.

`UserData.plan` is the website's plan object, with one app-only field:

```json
{ "series": "in-the-beginning", "start": "<lessonId>", "cadence": "daily | weekly | self",
  "startDate": "2026-12-20", "remind": "06:00", "created": 1766200000000,
  "mcheyne": { "startDate": "2026-12-20", "calendar": true } }
```

- The first six fields are exactly what `study/pwa.js` writes, so an app export opens on the site and back.
- `mcheyne` is the app's M'Cheyne plan. `calendar: true` means day 1 is January 1 every year (Feb 29 reads
  Feb 28); `false` means day 1 is `startDate`. The site ignores the field; with only M'Cheyne running the object
  has no `series`, and the site's importer (which requires `series`) skips it.
- `remind` is shared by both plans.

Read state uses `UserData.read` (key → date checked):

- Lessons: the lesson id, as the lesson screen and the site write it.
- M'Cheyne: `mcheyne:<day>/<reading>`, day 1–365 and reading 0–3 in the plan's column order (family, family,
  secret, secret). Example: `mcheyne:32/0` is the first reading of day 32 (Feb 1). A day counts as read when all its readings are checked.

## Status math

`seriesStatus()` is the website's `planStatus()`: due lessons = days since start ÷ (1 or 7) + 1, today's
lesson = the first unread one if it is due, "behind" = due unread lessons minus today's, complete vs caught up
by whether the series is still being written. One difference: at the reader's own pace the app never says
"behind" (the site does).

## Reminders (reader's choice, off by default)

- **Notification**: WorkManager one-time work, rescheduled after each run and whenever the plan changes;
  daily when M'Cheyne or a daily series plan runs, else weekly on the weekday the series plan started. Only
  posts when something is due. Asks for `POST_NOTIFICATIONS` on Android 13+ when turned on. No exact alarms;
  WorkManager survives reboots. The on/off switch is per device (SharedPreferences `plan_reminders`).
- **Add to calendar**: `CalendarContract` `ACTION_INSERT` with an `RRULE` (as the site's .ics); the calendar
  app saves it. No calendar permission.
