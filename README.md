# DRWN

**A widget for any launcher.** It isn't a launcher itself: it adds drawing to the home screen you already have,
and your icons, app drawer and other widgets stay as they are. It needs a launcher that supports widgets.

See-through, for Android 10+. Draw the first letters of an app's name on it: matches
appear whenever your finger pauses, most used first, and the top one opens when you lift your finger.
The app has no internet permission. If Android's own backup is on, it includes the app's settings, app
use and learned drawings, so they move to a new phone.

## Using it

- **Draw without lifting**, with letters on top of each other or side by side, capital or small.
- **A ring of matching apps** circles the drawing: the best at 12 o'clock and largest, then smaller down
  both sides. The name of the app that would open is above it.
- **Lift your finger** to open the top app.
- **Slide out to another app** and lift there to open that instead. The ring only changes when your finger
  pauses, never while it moves.
- **Slide down to the dots and pause** to choose any other app, or **to the cross** to cancel.
- **Hold** to pause drawing for 8 seconds, so the widget can be moved or resized.
- Swipes, your own gestures and single letters can each be assigned an app.

If you'd rather lift between strokes, move the slider in settings to add a wait before the app opens.
Starting another stroke during the wait cancels it, and you can tap an app, or tap empty space to
cancel.

### Learning

When you slide to an app, or choose it from the dots, and an app with another letter came first, the drawing
is remembered at once. If both start with the same letter, it takes two picks in a row. Any shape works, such
as a plus for a calculator. The latest choice wins, five drawings per app are kept, and settings can forget them.

In the unit test, 20 people's misread letters are corrected once each. Their second attempt at the same
letter then opens the right app 85% of the time, up from 46%, and their other letters are read as well as before.

If the wrong app opens and you draw again within 8 seconds, that app steps aside, the use isn't counted,
and the drawing is remembered for the app that opens instead, once you stay there.

### Ranking

"Most used" counts apps opened from DRWN, with older use fading over weeks. With the optional
usage access permission it also counts how often each app was opened over the last few days.

### Wallpapers

Sixteen designs in eight palettes, under Settings > Wallpaper. `Wallpapers.kt` draws them at the size of the
screen, so there are no image files; the area under the clock is kept plain for the drawing and the ring.

### Look and feel

The home screen stays empty; options only change what shows while drawing. There are three looks (Bare, Soft and
Glow), and under them settings for the line, the ring, the pause, animations and vibration. The line is light or
dark to suit the wallpaper, whoever set it.

A circle can mark the drawing area, in any colour and transparency. On Android 13+, touches between the circle
and the corners of the widget go to the launcher, so swiping there changes home screens.

### Icons

Suggested apps can have their original icons, icons in the colours of the wallpaper or a palette, or a single
colour. The last uses the app's own single-colour icon on Android 13+, or makes one. Icon packs work too. Icons
are drawn once and kept in storage, until the app is updated or another style is chosen.

### Ring

It shows up to 15 apps. It can be made larger than the widget, and then draws on a layer over the whole home
screen that never takes touches.

### Clock

A second widget shows the time in one of nine styles, in the colour of the line. Four of them are drawn anew every
minute by the accessibility service: One line, Circle, Words and Horizon. Tapping it opens the phone's
clock app.

### Gestures

Shapes, swipes and single letters can open an app, run an action (flashlight, lock, screenshot, notifications,
quick settings, recent apps, power menu, media) or open a shortcut from another app. Shortcuts that Android
reserves for the phone's launcher can't be used.

Apps can be hidden or given a nickname, and apps in a work profile are found like any other.

### Backup

Settings, gestures, learned drawings and app use can be saved to a file and restored on another phone.

### How the widget can be drawn on

Android widgets only receive taps. `PadService`, an accessibility service, keeps an invisible drawing surface
exactly over the widget; the app explains step by step how to turn it on. Without it, tapping the widget opens
a full-screen pad.

## Build

    ./gradlew testDebugUnitTest assembleDebug

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. When it is sideloaded, Android 13+
blocks the accessibility service until you choose App info > ⋮ > Allow restricted settings.

## How drawings are read

`Recognizer.kt` compares ink with 416 example letters: `res/raw/letters.bin` for separate strokes and
`res/raw/joined.bin` for letters drawn without lifting. `Search.kt` doesn't settle on letters first: it
scores every way of cutting the ink into letters, and moves between letters, against the names of the
installed apps, then weighs that against how often each app is used. `Ring.kt` places
the results, `RingPainter.kt` animates them, and `Reach.kt` tells sliding out to one apart from drawing.

How often the first result fits what was written, on 20 people's handwriting that the examples don't
include, with 70 common app names and no usage data:

| | 1 letter | 2 letters | 3 letters |
|---|---|---|---|
| Without lifting, on top of each other | 88% | 86% | 90% |
| Without lifting, side by side | | 81% | 81% |
| Separate strokes | 86% | 90% | 94% |

The people wrote separate letters; for the first two rows, the test joins them with straight lines, so
real joined writing may differ. The scoring weights were chosen using 10 of the 20 people. "Teach it my
handwriting" adds your own examples.

## Credits

Letter examples and test drawings come from
[UJI Pen Characters (Version 2)](https://archive.ics.uci.edu/dataset/177/uji+pen+characters+version+2)
by F. Prat, M. J. Castro, D. Llorens, A. Marzal and J. M. Vilar, UCI Machine Learning Repository,
CC BY 4.0. They were reduced and quantised by `tools/build_templates.py`.
