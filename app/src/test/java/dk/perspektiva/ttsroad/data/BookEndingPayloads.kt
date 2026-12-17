package dk.perspektiva.ttsroad.data

/**
 * Real answers from the routes behind DNF, Never again and the add form's warning, as server 1.12.0
 * wrote them (#573): a seeded library, a listener who DNF'd one book and swore off another, and then
 * picked the first back up.
 *
 * [MemoryDnf] is whole — every Hunt field the app ignores is in it, which is the point: the memory
 * is a large document and the app reads four things from it. The other two keep only the start of
 * `progress`.
 */
internal object BookEndingPayloads {
    /** `GET /api/me/hunt/fiction/3` after a DNF with a reason. */
    val MemoryDnf = """
        {
          "id": "0e4a43d1-b41d-4925-84ff-dc570730f89c",
          "fiction_id": 3,
          "identity": {
            "title": "Super Supportive",
            "author": "Sleyca",
            "source_type": "royalroad",
            "source_id": "63759",
            "canonical_url": "https://www.royalroad.com/fiction/63759",
            "aliases": [],
            "source_tags": ["Sci-fi"]
          },
          "feedback": {
            "status": "dnf",
            "favorite": false,
            "do_not_recommend": false,
            "ratings": {
              "overall": {"score": null, "note": null},
              "mc": {"score": null, "note": null},
              "world": {"score": null, "note": null},
              "power_dynamics": {"score": null, "note": null},
              "agency": {"score": null, "note": null},
              "progression": {"score": null, "note": null},
              "pacing": {"score": null, "note": null},
              "relationships": {"score": null, "note": null},
              "stakes": {"score": null, "note": null},
              "prose": {"score": null, "note": null},
              "romance": {"score": null, "note": null},
              "audio": {"score": null, "note": null}
            },
            "reasons": [],
            "notes": {"worked": null, "did_not_work": null, "stopped": "The pacing died."},
            "traits": [],
            "trait_notes": null
          },
          "progress": {
            "measurement_basis": "legacy_position_snapshot",
            "snapshot_at": "2026-12-17T14:28:00.701205Z",
            "chapters_imported": 3,
            "chapters_excluded": 0,
            "chapters_playable": 3,
            "chapters_unavailable": 0,
            "chapters_started": 3,
            "chapters_marked_played": 2,
            "playable_chapters_accounted_for": 2,
            "playable_chapter_equivalents": 2.3333333333333335,
            "playable_fraction_unknown_chapters": 0,
            "progress_percent": 77.77777777777779,
            "percentage_denominator": "nonexcluded_done_chapters_with_audio_path",
            "available_audio_seconds": 2700.0,
            "known_available_audio_seconds": 2700.0,
            "missing_playable_durations": 0,
            "progress_equivalent_seconds": 2100.0,
            "known_progress_equivalent_seconds": 2100.0,
            "remaining_audio_seconds": 600.0000000000001,
            "missing_progress_durations": 0,
            "content_speed": 1,
            "measured_playback_seconds": null,
            "measured_playback_window_days": null,
            "measured_playback_basis": "not_instrumented",
            "historical_sessions": null,
            "replays": null,
            "resumptions": null,
            "first_listened_at": null,
            "earliest_remaining_last_listened_at": "2026-01-03T20:00:00Z",
            "last_recorded_listened_at": "2026-11-01T12:00:00Z",
            "first_recorded_snapshot_at": "2026-01-03T20:00:00Z",
            "last_recorded_snapshot_at": "2026-12-17T14:28:00.370020Z",
            "coverage_since": null,
            "coverage_since_precision": null,
            "mark_origin": "unknown_playback_manual_or_import",
            "source_coverage": "unknown",
            "current_position": {
              "chapter": {"source_id": "63759002", "chapter_number": 2},
              "position_seconds": 300.0,
              "is_played": false,
              "last_recorded_listened_at": "2026-11-01T12:00:00Z",
              "selection_basis": "latest_recorded_listen_then_snapshot_update",
              "origin": "unknown_playback_manual_or_import"
            },
            "words": {
              "cached_total": 4500,
              "cached_chapters": 3,
              "missing_chapters": 0,
              "estimated_consumed": 3500.0,
              "estimated_consumed_known_subtotal": 3500.0,
              "missing_consumed_chapters": 0,
              "estimated_fraction": 0.7777777777777778,
              "measurement_basis": "cached_words_times_played_or_clamped_position_fraction"
            },
            "completion": {
              "available_playable_accounted_for": false,
              "caught_up": null,
              "story_completed": null,
              "source_story_completed": null
            },
            "uncertainty": [
              "positions_are_not_sessions",
              "played_origin_unknown",
              "source_catalog_coverage_unknown",
              "first_listen_and_replays_unknown",
              "snapshot_creation_is_not_listening_time"
            ]
          },
          "recorded_progress": {
            "measurement_basis": "legacy_position_snapshot",
            "snapshot_at": "2026-12-17T14:28:00.563096Z",
            "chapters_imported": 3,
            "chapters_excluded": 0,
            "chapters_playable": 3,
            "chapters_unavailable": 0,
            "chapters_started": 3,
            "chapters_marked_played": 2,
            "playable_chapters_accounted_for": 2,
            "playable_chapter_equivalents": 2.3333333333333335,
            "playable_fraction_unknown_chapters": 0,
            "progress_percent": 77.77777777777779,
            "percentage_denominator": "nonexcluded_done_chapters_with_audio_path",
            "available_audio_seconds": 2700.0,
            "known_available_audio_seconds": 2700.0,
            "missing_playable_durations": 0,
            "progress_equivalent_seconds": 2100.0,
            "known_progress_equivalent_seconds": 2100.0,
            "remaining_audio_seconds": 600.0000000000001,
            "missing_progress_durations": 0,
            "content_speed": 1,
            "measured_playback_seconds": null,
            "measured_playback_window_days": null,
            "measured_playback_basis": "not_instrumented",
            "historical_sessions": null,
            "replays": null,
            "resumptions": null,
            "first_listened_at": null,
            "earliest_remaining_last_listened_at": "2026-01-03T20:00:00Z",
            "last_recorded_listened_at": "2026-11-01T12:00:00Z",
            "first_recorded_snapshot_at": "2026-01-03T20:00:00Z",
            "last_recorded_snapshot_at": "2026-12-17T14:28:00.370020Z",
            "coverage_since": null,
            "coverage_since_precision": null,
            "mark_origin": "unknown_playback_manual_or_import",
            "source_coverage": "unknown",
            "current_position": {
              "chapter": {"source_id": "63759002", "chapter_number": 2},
              "position_seconds": 300.0,
              "is_played": false,
              "last_recorded_listened_at": "2026-11-01T12:00:00Z",
              "selection_basis": "latest_recorded_listen_then_snapshot_update",
              "origin": "unknown_playback_manual_or_import"
            },
            "words": {
              "cached_total": 4500,
              "cached_chapters": 3,
              "missing_chapters": 0,
              "estimated_consumed": 3500.0,
              "estimated_consumed_known_subtotal": 3500.0,
              "missing_consumed_chapters": 0,
              "estimated_fraction": 0.7777777777777778,
              "measurement_basis": "cached_words_times_played_or_clamped_position_fraction"
            },
            "completion": {
              "available_playable_accounted_for": false,
              "caught_up": null,
              "story_completed": null,
              "source_story_completed": null
            },
            "uncertainty": [
              "positions_are_not_sessions",
              "played_origin_unknown",
              "source_catalog_coverage_unknown",
              "first_listen_and_replays_unknown",
              "snapshot_creation_is_not_listening_time"
            ]
          },
          "created_at": "2026-12-17T14:28:00.569814Z",
          "updated_at": "2026-12-17T14:28:00.569814Z"
        }
    """.trimIndent()

    /** After Never again: still `status: dnf`, with `do_not_recommend` set. */
    val MemoryNeverAgain = """
        {
          "id": "ffd63002-623a-4339-80a7-f64849895790",
          "fiction_id": 2,
          "identity": {
            "title": "The Wandering Inn",
            "author": "pirateaba",
            "source_type": "royalroad",
            "source_id": "10073",
            "canonical_url": "https://www.royalroad.com/fiction/10073",
            "aliases": [],
            "source_tags": ["Fantasy", "Slice of Life"]
          },
          "feedback": {
            "status": "dnf",
            "favorite": false,
            "do_not_recommend": true,
            "ratings": {
              "overall": {"score": null, "note": null},
              "mc": {"score": null, "note": null},
              "world": {"score": null, "note": null},
              "power_dynamics": {"score": null, "note": null},
              "agency": {"score": null, "note": null},
              "progression": {"score": null, "note": null},
              "pacing": {"score": null, "note": null},
              "relationships": {"score": null, "note": null},
              "stakes": {"score": null, "note": null},
              "prose": {"score": null, "note": null},
              "romance": {"score": null, "note": null},
              "audio": {"score": null, "note": null}
            },
            "reasons": [],
            "notes": {"worked": null, "did_not_work": null, "stopped": "Too long for me."},
            "traits": [],
            "trait_notes": null
          },
          "progress": {
            "measurement_basis": "legacy_position_snapshot",
            "snapshot_at": "2026-12-17T14:28:00.819591Z",
            "chapters_imported": 6,
            "chapters_excluded": 0,
            "chapters_playable": 6,
            "chapters_unavailable": 0
          },
          "recorded_progress": {
            "measurement_basis": "legacy_position_snapshot",
            "snapshot_at": "2026-12-17T14:28:00.753269Z",
            "chapters_imported": 6,
            "chapters_excluded": 0,
            "chapters_playable": 6,
            "chapters_unavailable": 0,
            "chapters_started": 6,
            "chapters_marked_played": 6,
            "playable_chapters_accounted_for": 6,
            "playable_chapter_equivalents": 6.0,
            "playable_fraction_unknown_chapters": 0,
            "progress_percent": 100.0,
            "percentage_denominator": "nonexcluded_done_chapters_with_audio_path",
            "available_audio_seconds": 5400.0,
            "known_available_audio_seconds": 5400.0,
            "missing_playable_durations": 0,
            "progress_equivalent_seconds": 5400.0,
            "known_progress_equivalent_seconds": 5400.0,
            "remaining_audio_seconds": 0.0,
            "missing_progress_durations": 0,
            "content_speed": 1,
            "measured_playback_seconds": null,
            "measured_playback_window_days": null,
            "measured_playback_basis": "not_instrumented",
            "historical_sessions": null,
            "replays": null,
            "resumptions": null,
            "first_listened_at": null,
            "earliest_remaining_last_listened_at": "2026-09-10T07:30:00Z",
            "last_recorded_listened_at": "2026-09-15T07:30:00Z",
            "first_recorded_snapshot_at": "2026-09-10T07:30:00Z",
            "last_recorded_snapshot_at": "2026-12-17T14:28:00.345535Z",
            "coverage_since": null,
            "coverage_since_precision": null,
            "mark_origin": "unknown_playback_manual_or_import",
            "source_coverage": "unknown",
            "current_position": {
              "chapter": {"source_id": "10073006", "chapter_number": 6},
              "position_seconds": 900.0,
              "is_played": true,
              "last_recorded_listened_at": "2026-09-15T07:30:00Z",
              "selection_basis": "latest_recorded_listen_then_snapshot_update",
              "origin": "unknown_playback_manual_or_import"
            },
            "words": {
              "cached_total": 9000,
              "cached_chapters": 6,
              "missing_chapters": 0,
              "estimated_consumed": 9000.0,
              "estimated_consumed_known_subtotal": 9000.0,
              "missing_consumed_chapters": 0,
              "estimated_fraction": 1.0,
              "measurement_basis": "cached_words_times_played_or_clamped_position_fraction"
            },
            "completion": {
              "available_playable_accounted_for": true,
              "caught_up": null,
              "story_completed": null,
              "source_story_completed": null
            },
            "uncertainty": [
              "positions_are_not_sessions",
              "played_origin_unknown",
              "source_catalog_coverage_unknown",
              "first_listen_and_replays_unknown",
              "snapshot_creation_is_not_listening_time"
            ]
          },
          "created_at": "2026-12-17T14:28:00.755618Z",
          "updated_at": "2026-12-17T14:28:00.755618Z"
        }
    """.trimIndent()

    /** After Pick back up: listening again, and the old reason kept. */
    val MemoryPickedUp = """
        {
          "id": "0e4a43d1-b41d-4925-84ff-dc570730f89c",
          "fiction_id": 3,
          "identity": {
            "title": "Super Supportive",
            "author": "Sleyca",
            "source_type": "royalroad",
            "source_id": "63759",
            "canonical_url": "https://www.royalroad.com/fiction/63759",
            "aliases": [],
            "source_tags": ["Sci-fi"]
          },
          "feedback": {
            "status": "listening",
            "favorite": false,
            "do_not_recommend": false,
            "ratings": {
              "overall": {"score": null, "note": null},
              "mc": {"score": null, "note": null},
              "world": {"score": null, "note": null},
              "power_dynamics": {"score": null, "note": null},
              "agency": {"score": null, "note": null},
              "progression": {"score": null, "note": null},
              "pacing": {"score": null, "note": null},
              "relationships": {"score": null, "note": null},
              "stakes": {"score": null, "note": null},
              "prose": {"score": null, "note": null},
              "romance": {"score": null, "note": null},
              "audio": {"score": null, "note": null}
            },
            "reasons": [],
            "notes": {"worked": null, "did_not_work": null, "stopped": "The pacing died."},
            "traits": [],
            "trait_notes": null
          },
          "progress": {
            "measurement_basis": "legacy_position_snapshot",
            "snapshot_at": "2026-12-17T14:28:00.921256Z",
            "chapters_imported": 3,
            "chapters_excluded": 0,
            "chapters_playable": 3,
            "chapters_unavailable": 0
          },
          "recorded_progress": {
            "measurement_basis": "legacy_position_snapshot",
            "snapshot_at": "2026-12-17T14:28:00.882628Z",
            "chapters_imported": 3,
            "chapters_excluded": 0,
            "chapters_playable": 3,
            "chapters_unavailable": 0,
            "chapters_started": 3,
            "chapters_marked_played": 2,
            "playable_chapters_accounted_for": 2,
            "playable_chapter_equivalents": 2.3333333333333335,
            "playable_fraction_unknown_chapters": 0,
            "progress_percent": 77.77777777777779,
            "percentage_denominator": "nonexcluded_done_chapters_with_audio_path",
            "available_audio_seconds": 2700.0,
            "known_available_audio_seconds": 2700.0,
            "missing_playable_durations": 0,
            "progress_equivalent_seconds": 2100.0,
            "known_progress_equivalent_seconds": 2100.0,
            "remaining_audio_seconds": 600.0000000000001,
            "missing_progress_durations": 0,
            "content_speed": 1,
            "measured_playback_seconds": null,
            "measured_playback_window_days": null,
            "measured_playback_basis": "not_instrumented",
            "historical_sessions": null,
            "replays": null,
            "resumptions": null,
            "first_listened_at": null,
            "earliest_remaining_last_listened_at": "2026-01-03T20:00:00Z",
            "last_recorded_listened_at": "2026-11-01T12:00:00Z",
            "first_recorded_snapshot_at": "2026-01-03T20:00:00Z",
            "last_recorded_snapshot_at": "2026-12-17T14:28:00.370020Z",
            "coverage_since": null,
            "coverage_since_precision": null,
            "mark_origin": "unknown_playback_manual_or_import",
            "source_coverage": "unknown",
            "current_position": {
              "chapter": {"source_id": "63759002", "chapter_number": 2},
              "position_seconds": 300.0,
              "is_played": false,
              "last_recorded_listened_at": "2026-11-01T12:00:00Z",
              "selection_basis": "latest_recorded_listen_then_snapshot_update",
              "origin": "unknown_playback_manual_or_import"
            },
            "words": {
              "cached_total": 4500,
              "cached_chapters": 3,
              "missing_chapters": 0,
              "estimated_consumed": 3500.0,
              "estimated_consumed_known_subtotal": 3500.0,
              "missing_consumed_chapters": 0,
              "estimated_fraction": 0.7777777777777778,
              "measurement_basis": "cached_words_times_played_or_clamped_position_fraction"
            },
            "completion": {
              "available_playable_accounted_for": false,
              "caught_up": null,
              "story_completed": null,
              "source_story_completed": null
            },
            "uncertainty": [
              "positions_are_not_sessions",
              "played_origin_unknown",
              "source_catalog_coverage_unknown",
              "first_listen_and_replays_unknown",
              "snapshot_creation_is_not_listening_time"
            ]
          },
          "created_at": "2026-12-17T14:28:00.569814Z",
          "updated_at": "2026-12-17T14:28:00.885736Z"
        }
    """.trimIndent()

    /** `GET /api/me/hunt/known` for a DNF'd book's Royal Road address. */
    val KnownDnf = """
        {
          "memory_id": "0e4a43d1-b41d-4925-84ff-dc570730f89c",
          "ending": "dnf",
          "fiction_id": 3,
          "title": "Super Supportive",
          "author": "Sleyca",
          "canonical_url": "https://www.royalroad.com/fiction/63759",
          "cover_image_url": null,
          "status": "dnf",
          "status_label": "DNF",
          "do_not_recommend": false,
          "overall": null,
          "notes": {"worked": null, "did_not_work": null, "stopped": "The pacing died."},
          "updated_at": "2026-12-17T14:28:00.569814Z",
          "on_server": true,
          "enabled": true
        }
    """.trimIndent()

    /** The same for a sworn-off book, asked by bare id. */
    val KnownNeverAgain = """
        {
          "memory_id": "ffd63002-623a-4339-80a7-f64849895790",
          "ending": "never_again",
          "fiction_id": 2,
          "title": "The Wandering Inn",
          "author": "pirateaba",
          "canonical_url": "https://www.royalroad.com/fiction/10073",
          "cover_image_url": null,
          "status": "dnf",
          "status_label": "DNF",
          "do_not_recommend": true,
          "overall": null,
          "notes": {"worked": null, "did_not_work": null, "stopped": "Too long for me."},
          "updated_at": "2026-12-17T14:28:00.755618Z",
          "on_server": true,
          "enabled": true
        }
    """.trimIndent()

    /** `POST /api/fictions/3/dnf`. */
    val DnfResponse = """
        {"status": "dnf", "fiction_id": 3, "following": false, "enabled": true}
    """.trimIndent()

    /** `POST /api/fictions/2/never-again`, kept on the server. */
    val NeverAgainResponse = """
        {"status": "never_again", "fiction_id": 2, "following": false, "removed": false}
    """.trimIndent()

    /** `POST /api/fictions/3/pick-up`. */
    val PickUpResponse = """
        {"status": "listening", "fiction_id": 3, "following": true, "enabled": true}
    """.trimIndent()
}
