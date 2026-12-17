# `MainActivity.kt` composable map

`MainActivity.kt` is ~11k lines. **Do not read it whole** — it will exhaust an agent's context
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

Screens that already live in their own file are **not** listed here: `NewChaptersScreen.kt`,
`ListeningStatsScreen.kt`, `ServerLogsScreen.kt`, `AccountSecuritySettings.kt`,
`ServerStorageSettings.kt`, `RecentListeningSettings.kt`, `NotificationPermission.kt`,
`UpdateDialogs.kt`, `UpdateSettings.kt`, `VoicePicker.kt` (the voice picker and its favourites),
`CoverViewer.kt` (the full-size cover and the cover upload both screens share),
`PlayerArtwork.kt` (the player's artwork frame), `WrappedScreen.kt` (Wrapped, the year's recap) and
`StopListening.kt` (the Stop listening sheet, the stopped-book banner and the add sheet's
known-book notice).

| Composable | Line |
| --- | --- |
| `TtsRoadApp` | 510 |
| `LoginNotice` | 752 |
| `LoginScreen` | 761 |
| `AppTopBar` | 963 |
| `PrimaryNavigationBar` | 999 |
| `NavigationTabLabel` | 1076 |
| `NavigationCountBadge` | 1100 |
| `AppBottomBar` | 1118 |
| `MainScaffold` | 1132 |
| `LibraryScreen` | 1413 |
| `RefreshablePane` | 1597 |
| `FictionScreen` | 1633 |
| `ChapterListControls` | 2576 |
| `ChapterBulkSheet` | 2646 |
| `ChapterRangeDialog` | 2797 |
| `PlayerTitleBlock` | 2881 |
| `BookmarkMarkerLane` | 2927 |
| `PlayerActionButton` | 2987 |
| `PlayerToggleButton` | 3014 |
| `PlayerIconAction` | 3055 |
| `PlayerScreenBody` | 3115 |
| `PlayerScreen` | 3533 |
| `PerBookSpeedSwitch` | 4224 |
| `FineSpeedStepper` | 4262 |
| `SpeedOptionRow` | 4312 |
| `JumpBackSleepTimeField` | 4342 |
| `AnnouncedError` | 4376 |
| `SleepTimerOption` | 4389 |
| `SettingsSectionHeader` | 4519 |
| `ListeningScreen` | 4531 |
| `ListeningScreenBody` | 4577 |
| `SettingsRootScreen` | 4683 |
| `SettingsScreen` | 4708 |
| `BookmarksScreen` | 5866 |
| `BookmarkCard` | 5987 |
| `PronunciationReportsScreen` | 6036 |
| `PronunciationReportsBody` | 6135 |
| `PronunciationReportCard` | 6211 |
| `QueueScreen` | 6266 |
| `QueueRow` | 6542 |
| `QueueWhenEmptyCard` | 6634 |
| `DevicesScreen` | 6672 |
| `DeviceCard` | 6829 |
| `DeviceDetail` | 6886 |
| `ConfirmDialog` | 6899 |
| `MiniPlayerTitle` | 6935 |
| `MiniPlayerBar` | 6974 |
| `PlaybackErrorBanner` | 7038 |
| `TransportIconButton` | 7061 |
| `ContinueHero` | 7143 |
| `HorizontalChapterRail` | 7224 |
| `HorizontalFictionRail` | 7249 |
| `ChapterTile` | 7270 |
| `FictionTile` | 7322 |
| `ChapterRow` | 7383 |
| `FictionBookmarksSection` | 7595 |
| `StaleDownloadsNotice` | 7662 |
| `FictionsScreen` | 7707 |
| `FictionSortSheet` | 8071 |
| `BrowseScopeTabs` | 8143 |
| `FilterBar` | 8203 |
| `TagFilterBar` | 8336 |
| `TagFilterSheet` | 8341 |
| `SourceFilterBar` | 8361 |
| `SourceFilterSheet` | 8366 |
| `AddFictionSection` | 8416 |
| `AddFictionSheet` | 8632 |
| `SyncModeRow` | 8840 |
| `AddFictionSwitchRow` | 8889 |
| `FictionGridCard` | 9071 |
| `FictionDetailHeader` | 9168 |
| `ShareUrlRow` | 9486 |
| `AudiobookExportListItem` | 9511 |
| `FictionMaintenanceSheet` | 9580 |
| `FictionPollScopeSheet` | 9760 |
| `ProductionMeta` | 9833 |
| `FictionEditScreen` | 9859 |
| `MetadataField` | 10350 |
| `CoverFill` | 10381 |
| `CoverThumb` | 10409 |
| `EmptyCard` | 10447 |
| `ReaderScreen` | 10481 |
| `ReaderPage` | 10735 |
| `ReaderParagraph` | 10819 |
| `ReaderSettingsSheet` | 10903 |
| `ReaderOptionChip` | 10990 |
| `LoadingPane` | 11016 |
| `ErrorPane` | 11028 |
| `PlaybackSkipsSetting` | 11057 |
| `SettingsItem` | 11094 |
