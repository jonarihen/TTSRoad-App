# Listening on Android

These screenshots compare TTSRoad 0.26.0 with the redesign in [#593](https://github.com/jonarihen/TTSRoad-App/issues/593).
Both builds ran on the same Android 14 emulator with a test library, a 412 × 892 dp screen
and the default system text size. The books in the comparison deliberately have no covers,
so you can see how the app handles missing artwork.

## Home

Tap the cover or title to open the book. Resume picks up the chapter.
If the chapter is already playing, the button opens the player at the current position.
Each cover illustration is drawn on the phone and stays consistent across screens.

| 0.26.0 | Redesign |
| --- | --- |
| <img src="screenshots/listening/home-before.png" width="300" alt="Previous Home with initials on blank covers" /> | <img src="screenshots/listening/home.png" width="300" alt="Home with The Clockwork Forest, remaining time and three illustrated book covers" /> |

## New chapters

The bell on Home and the first card in Listening both open New chapters.
This library has 27 updates across 10 books. The number on the Listening tab counts
the 20 that are ready. Each book shows how many are ready, waiting or stalled.

| 0.26.0 | Redesign |
| --- | --- |
| <img src="screenshots/listening/updates-before.png" width="300" alt="Previous list of books with updates" /> | <img src="screenshots/listening/updates.png" width="300" alt="New chapters grouped by cover, title, chapter range and status" /> |

Tap a title for its updates in reading order. Play new starts with the earliest playable update.
To see the full chapter list, use Open book. Clearing several ready updates asks for confirmation
and applies to all books.

| Book updates | Book details |
| --- | --- |
| <img src="screenshots/listening/book-updates.png" width="300" alt="Four new chapters for one book, in reading order" /> | <img src="screenshots/listening/book.png" width="300" alt="Book page with chapter progress, follow and download controls, and a searchable chapter list" /> |

## Player

The player keeps one seek bar, with elapsed time on the left and time left at the current
speed on the right. The chapter list, reader and queue sit above the artwork. You can
pause or skip back from the mini player while browsing.

| 0.26.0 | Redesign |
| --- | --- |
| <img src="screenshots/listening/player-before.png" width="300" alt="Previous player with two progress indicators" /> | <img src="screenshots/listening/player.png" width="300" alt="Player showing the current chapter, cover, seek bar, transport, speed and sleep controls" /> |

## Finding a book

Search by title, author or tag in Browse. The Listening shortcut previews covers from
the books with updates. The mini player stays within reach when you leave the full player.

| Browse | Listening |
| --- | --- |
| <img src="screenshots/listening/browse.png" width="300" alt="Browse with search, shelf filters and two columns of books" /> | <img src="screenshots/listening/listening.png" width="300" alt="Listening with chapter updates, queue, bookmarks, stats and the mini player" /> |

## First use and night mode

The open book and waveform carry through from the launcher to sign-in. Under Settings →
Playback & sleep, Night mode uses a black background and dimmer text.

| Sign-in | Night mode |
| --- | --- |
| <img src="screenshots/listening/sign-in.png" width="300" alt="Sign-in form with the open-book and waveform mark" /> | <img src="screenshots/listening/night.png" width="300" alt="Settings at night with a black background and softer labels" /> |
