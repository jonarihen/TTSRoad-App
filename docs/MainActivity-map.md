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

- `LoginScreen.kt` handles sign-in. `RoadScaffold.kt` and `RoadNavigation.kt` place the app bars
  and side navigation. `EditorExit.kt` checks for unsaved book changes.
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
| `TtsRoadApp` | 495 |
| `MainScaffold` | 744 |
| `RestoreChapterNotices` | 1082 |
| `LibraryScreen` | 1106 |
| `RefreshablePane` | 1300 |
| `FictionScreen` | 1334 |
| `ChapterListControls` | 2451 |
| `BookActionsSheet` | 2541 |
| `BookActionHeading` | 2557 |
| `ChapterBulkSheet` | 2568 |
| `ChapterRangeDialog` | 2715 |
| `PlayerTitleBlock` | 2789 |
| `BookmarkMarkerLane` | 2848 |
| `PlayerScreenBody` | 2903 |
| `PlayerScreen` | 3250 |
| `SettingsSectionHeader` | 3921 |
| `ListeningScreen` | 3938 |
| `ListeningScreenBody` | 3986 |
| `DestinationDivider` | 4070 |
| `SettingsRootScreen` | 4082 |
| `SettingsDestination` | 4108 |
| `DestinationRow` | 4126 |
| `SettingsScreen` | 4183 |
| `BookmarksScreen` | 5245 |
| `BookmarkCard` | 5363 |
| `PronunciationReportsScreen` | 5412 |
| `PronunciationReportsBody` | 5511 |
| `PronunciationReportCard` | 5584 |
| `QueueScreen` | 5639 |
| `QueueRow` | 5912 |
| `QueueWhenEmptyCard` | 6004 |
| `DevicesScreen` | 6042 |
| `DeviceCard` | 6197 |
| `DeviceDetail` | 6253 |
| `ConfirmDialog` | 6266 |
| `PlaybackErrorBanner` | 6302 |
| `TransportIconButton` | 6328 |
| `FictionBookmarksSection` | 6429 |
| `StaleDownloadsNotice` | 6495 |
| `FictionsScreen` | 6523 |
| `FictionSortSheet` | 6888 |
| `TagFilterSheet` | 7055 |
| `SourceFilterSheet` | 7076 |
| `AddFictionSection` | 7126 |
| `AddFictionSheet` | 7414 |
| `SyncModeRow` | 7710 |
| `AddFictionSwitchRow` | 7745 |
| `ShareUrlRow` | 7954 |
| `AudiobookExportListItem` | 7979 |
| `FictionMaintenanceSheet` | 8029 |
| `FictionPollScopeSheet` | 8205 |
| `FictionEditScreen` | 8280 |
| `MetadataField` | 8760 |
| `EmptyCard` | 8793 |
| `ReaderScreen` | 8826 |
| `ReaderPage` | 9080 |
| `ReaderParagraph` | 9159 |
| `ReaderSettingsSheet` | 9243 |
| `ReaderOptionChip` | 9338 |
| `LoadingPane` | 9365 |
| `ErrorPane` | 9377 |
| `PlaybackSkipsSetting` | 9408 |
| `SettingsItem` | 9444 |
