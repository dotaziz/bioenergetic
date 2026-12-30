# Bioenergetic Exercises: app plan

An Android app that guides one person through bioenergetic exercises. A 3D person demonstrates each
movement while a voice gives the cues. It works offline, needs no account, and has no adverts.

## Navigation

Three tabs: **Today**, **Exercises**, **You**. The player is full screen with no tabs.

```
First run:  Welcome > Safety check > Your guide > Your space > Today
Today    >  Session preview > Player > How do you feel? > Today
Exercises > Exercise detail > Player (single exercise)
You      >  Your guide | Your space | Safety | Voice and reminders | History | About
```

## Screens

### First run (about one minute)

| Screen | What it does |
|---|---|
| Welcome | The guide does the basic grounding bend. One line on what the app is. "Get started". |
| Safety check | Optional questions: back problem, recent surgery or injury, pregnancy, high blood pressure or heart condition, glaucoma, dizziness, neck problem, currently in mental health treatment. States that this is not therapy or medical advice. |
| Your guide | Choose the avatar (see below). Can be skipped. |
| Your space | What is available: mat, bed or mattress, chair, stool, blanket, towel, racket, a partner. |

### Today

- Session length: 15 min, 30 min, 1 hour, 2 hours, Full book.
- One main button, "Start 30 minutes", using the last length chosen.
- "Continue" appears when a session or the full book was left unfinished.
- Quick starts: "Only 2 minutes" (exercise 1), "Wind down" (breathing, for the evening).

### Session preview

- The ordered list with minutes for each exercise, total time and equipment.
- Swap, remove or reorder. The balancing rules below are re-applied after each change.
- Leaves out what the user has no equipment for, and says how many were left out.

### Player

- The avatar fills the screen. Drag to orbit, pinch to zoom, double tap to reset the view.
- Bottom: exercise name, current cue, time left, previous, pause, next.
- Extra controls: half speed, show from the side, mirror, repeat, voice on or off, captions.
- Each exercise runs **watch, get ready, do, notice, rest**. "Notice" asks what the user feels.
- "Too much" is always visible. It pauses, shows the resting position and offers a gentler version,
  a skip, or ending the session.
- Voice keeps going with the screen locked. The screen stays on while the player is visible.
- An incoming call or headphones being unplugged pauses the session.

### How do you feel?

- One tap for body feeling, one for mood, and an optional private note.

### Exercises

- All 102 exercises and their variations, grouped as in the book.
- Search. Filter by position, body area, equipment, time, solo or partner. Favourites.

### Exercise detail

- Looping avatar demo, purpose, steps, what to notice, cautions, equipment, book page number.
- "Start", "Add to my session", "Favourite".

### Your guide (avatar designer)

- Live 3D preview that breathes and turns.
- Body, skin tone, face, hairstyle, outfit, outfit colour. "Surprise me" and "Reset".
- The second person in partner exercises can be customised the same way.

### You

- History: days practised and total minutes. No streak pressure: the book says lapses are fine.
- Voice, speech speed, captions, reminder time, text size, light or dark theme.
- "Delete my data" and "Export my data".

## Sessions

Built in `core/.../Planner.kt` from `content/plan.json`: one arc of exercises, each marked with the
shortest session it belongs to.

| Length | Shape |
|---|---|
| 15 min | Warm up, bow, forward bend, weight on one leg, shoulders, belly breathing |
| 30 min | Adds stance, hips, neck, face, trembling legs |
| 1 hour | Adds sitting, eyes, kicking, more breathing; the stool and massage when available |
| 2 hours | Adds fists, bed, towel, ankles, feet, reaching out, more stool work |
| Whole book | Every exercise in book order, over many sittings; the place is kept |

Rules, all tested:

1. A session never runs over, counting 35 seconds per exercise to watch, settle and notice.
2. Every backward arch, and all stool work, is followed by the forward bend.
3. It starts with a warm-up and ends with belly breathing.
4. Stool and partner exercises appear only when the person says they have a stool or company.
5. The tantrum is only in the whole book and only in company. The back walk and lower back massage are never in a timed session.

Built 2026-12-30: swapping or leaving out an exercise (kept until undone), daily variety beyond the 15 minute
core, seven sessions for a need and a 14 day beginner's path (`content/guided.json`), feelings before and
after with a private note, slower pace (never on the stool), larger text, and voice only practice with the
screen off (`session/Listening.kt`, led by `session/Narrator.kt`).

## Safety

- Answers from the safety check leave exercises out of planned sessions, and the exercise page says why.
  The rules are in `content/safety.json`: drawn from each exercise's own cautions, then made stricter.
  **No health professional has checked them. That must happen before any release.**
- Exercise 76 (temper tantrum) needs a second person, as the book requires. It never appears in a solo
  session and opens with a confirmation.
- Back walk (102) and strong massage show a warning about back problems and body weight.
- The app is more cautious than the 1977 text: it says to stop at pain, never to hold until it hurts,
  and avoids fast or full head circles.
- Breathing exercises explain tingling and dizziness from over-breathing, and what to do.
- If strong feelings come up: how to stop, how to settle, and advice to contact a professional.

## Privacy

Everything stays on the phone. No analytics and no network permission. Safety answers and notes are
left out of cloud backup.

## Content and rights

Instructions are written fresh, with page numbers pointing to the reader's own copy. The book's text and
drawings are not copied into the app. **Before any public release**, get advice or permission from the
Alexander Lowen Foundation: covering every exercise in the same order may need a licence.
Avatar parts are CC0.

## How it is built

| Module | Contents | iOS later |
|---|---|---|
| `core` (Kotlin Multiplatform) | Movement engine, exercise format, session builder, safety rules | Reused through KMP |
| `content` | Exercise JSON, avatar files | Reused as is |
| `app` | Compose screens, Filament player, voice, storage | Written in SwiftUI |

## Order of work

1. Movement engine, exercise format, automatic pose checks.
2. Avatar on the phone with 5 test exercises: 4 (standing), 5 (lying), 83 (stool), 95 (partner), 62 (face).
   **User approves the movement here.**
3. About 30 agents: 22 animate the exercises, 5 check them against the book, 3 build and test screens.
4. Session builder, screens, avatar designer, voice.
5. Test on the phone: speed, memory, battery, large text, TalkBack, offline.

Not in version 1: iOS, accounts, sync, payments, custom exercises, wearables.

## Ideas from the Breathe app (collected 2026-12-29)

Built: 1 to 9 (the tabs are About, How to do it, How it feels; settling has a Start now button instead of a setting). Notes on 6 to 9: up to 5 rounds, backward arches 2, stool, tantrum and back walk 1; named sets; settings hold two voices, sounds, vibration, one daily reminder that is skipped after practice, and colours. The record shows days and total time only. Not built: speech speed, text size, a hide timer.

Breathe is a breathing app Aziz likes. Borrow the ideas, not the look.

1. Running screen: controls fade after a few seconds and return on a tap. Pause and "Too much?" stay visible.
2. A short settling moment with a countdown before the movement starts, with a setting to skip it.
3. Quiet nature sounds under the voice, with separate voice and sound volumes. Sounds need a licence that allows app use.
4. One soft colour per need, carried from the exercise list to the exercise page and the session.
5. Exercise page split into About, Benefits and Method. "Take care" stays visible outside the tabs.
6. Repeat or length control per exercise, with the stool's safety limits kept.
7. Several saved, named sets instead of one.
8. Settings: voice, sound, vibration on a change of movement, daily reminder, theme, hide timer.
9. Progress: days practised and total time.

Not taking: streaks and streak reminders, breath-hold scores, health claims such as lower blood pressure.

## Avatar, pictures, voices and size (2026-12-30)

- **Guide moves with the page:** wherever the guide stands above words (`ui/Lift.kt`), it scrolls away with them and returns at the top. The avatar designer keeps it in view, so each choice can be seen.
- **Avatar:** built by `tools/character` from CC0 parts kept in `~/.cache/bioenergetic-character` (`fetch.py` gets them again). See `docs/AVATAR.md`. Check a new build with `stage/shoot.py`, which uses the app's real engine.
- **Exercise pictures:** `studio cards content/exercises/*.json` writes PNG files. Convert them to WebP (quality 82) before building, because the app reads only WebP.
- **Voices:** `tools/voice/record.py`, Opus at 18 kbit/s. The first recordings, at 28 kbit/s, are in `~/.cache/bioenergetic-voice/original`.
  - The woman's voice is in the app (`content/voice`).
  - The man's voice is an on-demand Google Play asset pack (`voice-gentle`). It arrives only when someone asks, and the app needs no internet permission. New lines must be recorded into `voice-gentle/src/main/assets/voice-michael` too.
- **Builds:** `assembleDebug` for tests, `assemblePhone` for a small build that updates the debug one on a phone, `bundleRelease` for Google Play, which sends each phone only what it needs. To try the voice download without Play, use bundletool with `--local-testing`.

## Desktop (2026-12-30)

- **Modules:** the screens, sessions and settings moved from `app` to `shared` (Kotlin and Compose Multiplatform). `app` keeps what needs Android; `desktop` has the window, 3D guide and sound.
- **3D guide:** `desktop/.../DesktopStage.kt` is a port of `AvatarStage.kt` on filament-kmp, an unofficial library that wraps the same Filament version. Android stays on Google's own. Change lighting or framing in both.
- **Model files:** a mesh that no node uses crashes the desktop loader.
- **Layout:** at 840 x 560 dp and above, the guide stands beside the page (`isWide` in `ScreenFrame.kt`). Large Android tablets get this too.
- **Left out on desktop:** reminder, vibration, voice only practice and the voice download, as both voices are included.
- **Not done:** Windows and Mac have not been tried, their installers must be made there, and Windows does not yet keep the screen on during a session.
- **iOS later:** `shared` still uses Java's date classes.
