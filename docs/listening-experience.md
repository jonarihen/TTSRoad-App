# Listening on Android

These screenshots compare TTSRoad 0.26.0 with the redesign in [#593](https://github.com/jonarihen/TTSRoad-App/issues/593).
Both builds ran on the same Android 14 emulator with a test library and the default system
text size. The portrait screens are 412 × 892 dp. The books deliberately have no covers,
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
speed on the right. In portrait, the chapter list, reader and queue sit above the artwork.
You can pause or skip back from the mini player while browsing.

| 0.26.0 | Redesign |
| --- | --- |
| <img src="screenshots/listening/player-before.png" width="300" alt="Previous player with two progress indicators" /> | <img src="screenshots/listening/player.png" width="300" alt="Player showing the current chapter, cover, seek bar, transport, speed and sleep controls" /> |

## Finding a book

Search by title, author or tag in Browse. The Listening shortcut previews covers from
the books with updates. The mini player stays within reach when you leave the full player.

| Browse | Listening |
| --- | --- |
| <img src="screenshots/listening/browse.png" width="300" alt="Browse with search, shelf filters and two columns of books" /> | <img src="screenshots/listening/listening.png" width="300" alt="Listening with chapter updates, queue, bookmarks, stats and the mini player" /> |

## Stopped books

Open **Browse → Stopped** and choose **DNF** or **Never again**. Search and filters apply
to the list you’re viewing. Tap a book and choose **Pick back up** to put it back in All
and Following. Press Back from Stopped to return to your previous search.

These [#597](https://github.com/jonarihen/TTSRoad-App/issues/597) screenshots show the same
13 books for one listener. Ten are followed and one is simply unfollowed. The other two
appear only in their respective stopped lists.

| All | Stopped → DNF |
| --- | --- |
| <img src="screenshots/browse/all.png" width="300" alt="All shows 11 books including the 10 followed by this listener" /> | <img src="screenshots/browse/stopped.png" width="300" alt="DNF shows West of the Canal. Never again has one book on its own tab." /> |

## First use and night mode

The open book and waveform carry through from the launcher to sign-in. Under Settings →
Playback & sleep, Night mode uses a black background and dimmer text.

| Sign-in | Night mode |
| --- | --- |
| <img src="screenshots/listening/sign-in.png" width="300" alt="Sign-in form with the open-book and waveform mark" /> | <img src="screenshots/listening/night.png" width="300" alt="Settings at night with a black background and softer labels" /> |

## Landscape

These two screens use a smaller phone rotated to 640 × 320 dp. The tabs move to the side
and the mini player shares the top row with the page title. In the full player, you can start
or pause playback, skip a chapter or jump back a few seconds without scrolling.

<img src="screenshots/listening/landscape-updates.png" width="650" alt="New chapters in landscape with side navigation and a compact mini player" />

<img src="screenshots/listening/landscape-player.png" width="650" alt="Player in landscape with the title and cover beside the transport controls" />
