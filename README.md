# MyMusic

An offline-first Android music player built with Kotlin, Jetpack Compose, Media3, and Room. Minimum Android version: 10 (API 29).

## Build and install

1. Open the repository in Android Studio with JDK 17+ and Android SDK 35.
2. Sync Gradle, then run the `app` configuration on an Android device.
3. Grant audio access when prompted so the library can scan local files.

From a terminal, run `./gradlew :app:assembleDebug` (or `gradlew.bat :app:assembleDebug` on Windows). The APK is created at `app/build/outputs/apk/debug/app-debug.apk`.

For checking scrolling and animation performance, use `./gradlew :app:assemblePerformance`. This creates `app/build/outputs/apk/performance/app-performance.apk` with R8 optimization and resource shrinking, without debugger overhead. It uses the same development signing key as the debug build and can update it in place.

Metadata lookup is optional and uses MusicBrainz, Cover Art Archive, and LRCLIB. No API credentials are required.

Audiobook metadata uses [Open Library Search](https://openlibrary.org/dev/docs/api/search) and [Google Books](https://developers.google.com/books/docs/v1/reference/volumes/list) as a fallback. Title and author must match before online data is accepted. Book descriptions and covers are cached locally; embedded covers take priority. Provider availability and catalog coverage vary, and failed lookups leave local names intact. The refresh button on the bookshelf retries lookups.

## Audiobooks

- Put each book in a separate folder under `Audiobooks/` or `Аудиокниги/`. Each folder becomes one book on the shelf, with its own cover, author, duration, chapter list, and **Continue listening** button. CD/Disc/Part subfolders remain inside their parent book. Files in the root folder use album/author tags or a shared filename prefix to group chapters. Files are indexed in place; the app does not move or rename your audio files.
- Chapters sort numerically (`1`, `2`, `10`), recognize `01_02`, `Chapter 1 Part 2`, and `Глава 1 Часть 2`, and display readable chapter/part labels. Completing a chapter automatically starts the next chapter of the same book. Book playback disables shuffle, repeat, random music continuation, and crossfade.
- Every book saves its own chapter and position, including when switching to music or another book. **Continue listening** resumes directly from each book card; tapping a chapter starts that chapter from the beginning. Finished books can be replayed. The most recently listened unfinished book is highlighted at the top of the shelf.
- Naturally completed chapters receive a **Listened** checkmark; the mark can also be toggled manually without changing the saved listening position. Book cards and the book folder show the remaining listening time. Skipping ahead does not mark skipped chapters as listened.
- The audiobook player has a sleep timer for 10–90 minutes or the end of the current chapter, plus 30-second skip controls. Its output-routing button is replaced by the timer. The book title, author, and chapter are carried into player metadata. Author/writer tags and `Author - Book` names or `Audiobooks/Author/Book` paths fill missing author information.
- Missing artwork gets a cached illustration from seven palettes and five designs. The same cover is used on the shelf, in the minimized and full players, and in playback metadata. Covers are generated on a background dispatcher; transitions and press animations stop after completing.
- The audiobook library has a horizontal cover gallery, search by title and author, and source links for fetched metadata. Finished books are kept on a separate swipeable shelf. The archive stores the title, author, and a small copy of the cover in the app, so the entry stays visible after removing the audio. Previously completed books still in the library are added to the archive.
- Existing libraries migrate without clearing tracks or playlists, then rescan once to record source folders and filenames.
- Chapter filenames such as `01 - lun - glava001m.mp3` cannot override a meaningful book folder with a guessed title or author. Old cached metadata is checked against the corrected book identity; restored playback queues also receive the corrected title and cover.
- Finished books stand on a shared wooden shelf. New covers settle onto the shelf and lean slightly during horizontal scrolling. The active book cover sways and the player illustration turns its pages during playback. Decorative animations can be disabled in Appearance.

## Library and playback

- MediaStore scans local tracks; Media3 provides background playback, audio focus, a media notification, and lock-screen controls.
- The home screen starts with a compact Smart Mix button and three tabs for Albums, Tracks, and Artists. The library has search, sort and lossless filtering, a mini-player, and output selection. Swipe up on the mini-player, swipe across album art to skip tracks, or long-press the mini-player for the queue.
- **Smart Mix** keeps a persistent rotation across fresh starts and background queue refills. Tracks count toward the rotation when they begin playing. Pending tracks are excluded from refills, recent songs cool down, and artists are spaced when alternatives exist. Likes influence selection moderately. Mixes disable shuffle/repeat so Media3 respects the selected order.
- The library menu opens **Liked tracks** and **Statistics**. Statistics count music starts and show daily activity, track and artist rankings, discovery, peak starting hour, and streaks.
- Tapping **Music** in the bottom navigation returns to the album grid, clears search, and scrolls to the top. On the full player, use the down arrow to return to the previous page. Queue and Lyrics are available below its main controls.
- Tap a song row, including its title or artist credits, to play it. Artist and album links in song metadata are available in the full-screen player. Albums use MediaStore album IDs and album tags; explicit collaboration credits appear under each credited artist.
- In the full-screen player, tap the title or album name to open the album, or tap an artist credit to open that artist. Back returns to the player. Tapping the minimized player's artwork or metadata opens the full player.
- The last queue, track, and position are restored on launch, paused until you press play. Listening stats show the top tracks and artists for the last week or month.
- Playlists support adding songs, long-press drag reordering, and sideways swipe removal. A local `playlists-backup.json` is rewritten when playlists change, with a second copy in `Downloads/MyMusic` that survives uninstall. Settings can export or restore it through Android's document picker.
- The duplicate finder computes SHA-256 over file contents and groups exact matches. Optional automatic cleanup keeps one copy, prioritizing the playing track and playlist references. Android asks for confirmation before deleting files owned by other apps.
- The home-screen widget has compact and expanded layouts, artwork, previous/play/next controls, and a native clock/progress display. Metadata and buttons update independently of image loading. Tapping its title opens the full player; passive refreshes do not start the audio service.

The collapsed player uses one metadata/artwork tree during rapid skips, with a short layer fade instead of overlapping sliding rows. Its progress clock samples twice per second; the full player uses 100 ms samples for seeking and lyrics. Playback animations suspend when paused or backgrounded. Repeated queue snapshot requests are coalesced, bookmark observation decodes on IO, and periodic checkpoints run every five seconds; pause, seek, chapter change, and service shutdown still save the current position. An abrupt process kill can lose up to five seconds since the last checkpoint.

## Settings and metadata

Embedded and local metadata take priority. MusicBrainz and Cover Art Archive can fill missing metadata and artwork; results are cached in Room and local storage. LRCLIB supplies lyrics; timestamped lines auto-scroll and can be tapped to seek. Online matches are not guaranteed.

The player uses a glass-style seek rail with a decorative rhythm pattern. Lyrics follow the playback clock and support per-track timing adjustment when a source is offset. Listening statistics are available in Settings.

The UI has English and Russian resources. Settings lets you choose the system language, English, or Russian. **Settings → Appearance** offers Dark, Light, and System themes, separate accent, background, and Smart Mix colors, four fonts, a two- or three-column album grid, and a decorative animation switch. Settings also contains a sleep timer, crossfade duration, playlist backup controls, and duplicate scanning.

The equalizer and BassBoost use Android's audio effects on the active Media3 audio session. Availability and band count vary by device.

## Verification and limits

`./gradlew :app:testDebugUnitTest` runs 69 local tests for smart-mix rotations, cooldowns, artist spacing, likes, queue exclusions, listening insights, random continuation, album/artist grouping, sorting, lyric timing, duplicate retention, indexed browsing, full-player navigation, progress rendering, book grouping, author extraction, chapter numbering, metadata matching, remaining time, listened marks, and independent book positions. `SmartMixFlowTest` exercises the real mix button, fresh queues that exclude the active track, background refill across the rotation boundary, hearts and the liked collection, listening insights, and returning home from the full player, statistics, search, and a scrolled library. The original player and audiobook instrumentation tests cover navigation, seeking, chapter advance, independent book bookmarks, listened marks, the finished shelf after file removal, and sleep timers. Fixtures are removed and previous state restored afterward. Android lint reports zero errors. Widget and collapsed-player checks are recorded in `design/widget-performance-validation.md`; smart-mix checks are in `design/smart-mix-validation.md`; earlier physical-phone checks are in `design/phone-library-validation.md` and `design/device-validation.md`.

Download the installable APK from [GitHub Releases](https://github.com/dantefq/mymusic-android/releases). Preview APKs are development builds signed with the development key; they are not production releases.

Output routing depends on devices and routes offered by Android. SHA-256 duplicate detection identifies byte-identical files, so different encodings of the same audio are not reported as duplicates. Artist splitting recognizes explicit credit separators such as `feat.`, `ft.`, and semicolons; ambiguous punctuation in artist names is preserved.

Approved redesign references are in [design/](design/).
