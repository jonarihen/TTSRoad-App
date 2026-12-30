# `MainActivity.kt` composable map

`MainActivity.kt` is ~9.6k lines. **Do not read it whole** — it will exhaust an agent's context
before any work gets done. Use this map to find a starting line, then read a window around it.

**Line numbers drift with every edit.** Treat them as a hint, not a fact: confirm with

```bash
grep -n "fun TheName" app/src/main/java/dk/perspektiva/ttsroad/MainActivity.kt
```

Regenerate this table after a large refactor:

```bash
grep -n "^@Composable" -A3 app/src/main/java/dk/perspektiva/ttsroad/MainActivity.kt \
  | grep -E "fun [A-Z]" \
  | sed -E 's/^([0-9]+)-(private |internal |public )?fun ([A-Za-z0-9_]+).*/\1 \3/' \
  | sort -n
```

## Related files

These files live alongside `MainActivity.kt`.

- `LoginScreen.kt` handles sign-in. `RoadNavigation.kt` draws the app bars. `EditorExit.kt`
  checks for unsaved book changes.
- `HomeShelf.kt` and `BrowseShelf.kt` draw the shelves and their controls. `BookJacket.kt`
  handles missing artwork and `CoverViewer.kt` handles full-size covers and uploads.
- `FictionDetailHeader.kt` and `ChapterRowLayout.kt` draw the book page. `ChapterUpdatesCard.kt`
  links to `NewChaptersScreen.kt`. `NotificationPermission.kt` handles permission prompts.
- `MiniPlayer.kt`, `PlayerControls.kt`, `PlayerArtwork.kt` and `PlayerSheets.kt` contain player
  components. `StopListening.kt` handles stopping and resuming a book.
- `ListeningStatsScreen.kt`, `WrappedScreen.kt` and `ServerLogsScreen.kt` contain their own screens.
- Settings components live in `AccountSecuritySettings.kt`, `ServerStorageSettings.kt`,
  `ListeningStateSettings.kt`, `RecentListeningSettings.kt`, `FictionHuntSettings.kt`,
  `VoicePicker.kt`, `UpdateDialogs.kt` and `UpdateSettings.kt`.

## Composables in `MainActivity.kt`

| Composable | Line |
| --- | --- |
| `TtsRoadApp` | 499 |
| `MainScaffold` | 748 |
| `RestoreChapterNotices` | 1103 |
| `LibraryScreen` | 1127 |
| `RefreshablePane` | 1321 |
| `FictionScreen` | 1355 |
| `ChapterListControls` | 2472 |
| `BookActionsSheet` | 2562 |
| `BookActionHeading` | 2578 |
| `ChapterBulkSheet` | 2589 |
| `ChapterRangeDialog` | 2736 |
| `PlayerTitleBlock` | 2816 |
| `BookmarkMarkerLane` | 2869 |
| `PlayerScreenBody` | 2924 |
| `PlayerScreen` | 3231 |
| `SettingsSectionHeader` | 3902 |
| `ListeningScreen` | 3919 |
| `ListeningScreenBody` | 3967 |
| `DestinationDivider` | 4051 |
| `SettingsRootScreen` | 4063 |
| `SettingsDestination` | 4089 |
| `DestinationRow` | 4107 |
| `SettingsScreen` | 4164 |
| `BookmarksScreen` | 5226 |
| `BookmarkCard` | 5344 |
| `PronunciationReportsScreen` | 5393 |
| `PronunciationReportsBody` | 5492 |
| `PronunciationReportCard` | 5565 |
| `QueueScreen` | 5620 |
| `QueueRow` | 5893 |
| `QueueWhenEmptyCard` | 5985 |
| `DevicesScreen` | 6023 |
| `DeviceCard` | 6178 |
| `DeviceDetail` | 6234 |
| `ConfirmDialog` | 6247 |
| `MiniPlayerBar` | 6281 |
| `PlaybackErrorBanner` | 6305 |
| `TransportIconButton` | 6331 |
| `FictionBookmarksSection` | 6432 |
| `StaleDownloadsNotice` | 6498 |
| `FictionsScreen` | 6526 |
| `FictionSortSheet` | 6891 |
| `TagFilterSheet` | 7058 |
| `SourceFilterSheet` | 7079 |
| `AddFictionSection` | 7129 |
| `AddFictionSheet` | 7417 |
| `SyncModeRow` | 7713 |
| `AddFictionSwitchRow` | 7748 |
| `ShareUrlRow` | 7957 |
| `AudiobookExportListItem` | 7982 |
| `FictionMaintenanceSheet` | 8032 |
| `FictionPollScopeSheet` | 8208 |
| `FictionEditScreen` | 8283 |
| `MetadataField` | 8763 |
| `EmptyCard` | 8796 |
| `ReaderScreen` | 8829 |
| `ReaderPage` | 9083 |
| `ReaderParagraph` | 9167 |
| `ReaderSettingsSheet` | 9251 |
| `ReaderOptionChip` | 9338 |
| `LoadingPane` | 9365 |
| `ErrorPane` | 9377 |
| `PlaybackSkipsSetting` | 9408 |
| `SettingsItem` | 9444 |
