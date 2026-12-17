package dk.perspektiva.ttsroad.data

/**
 * Real `GET /api/me/wrapped` answers, as server 1.12.0 wrote them (#573).
 *
 * [Full] and [Empty] were produced by the server's own route over a seeded SQLite library — four
 * books, a ten-day streak, a binge, chapters marked in bulk — and [WebFixture] is `FULL_PAYLOAD` from
 * the server's `tests/test_wrapped.py`, the year its web story is tested against. Decoding the
 * server's own bytes is what proves the DTOs; a payload written by hand would only prove that the
 * hand and the DTO agree.
 */
internal object WrappedPayloads {
    /** A partial 2026, read in Europe/Copenhagen, with every card in it. */
    val Full = """
        {
          "api_version": 1,
          "year": 2026,
          "years": [2026],
          "timezone": "Europe/Copenhagen",
          "partial": true,
          "through": "2026-12-17",
          "through_label": "17 December",
          "generated_at": "2026-12-17T14:28:00.434955Z",
          "has_data": true,
          "marked": {"chapters": 5, "seconds": 4500.0, "time_label": "1h 15m"},
          "totals": {
            "seconds": 19200.0,
            "minutes": 320,
            "minutes_label": "320",
            "hours_label": "5.3",
            "time_label": "5h 20m",
            "chapters_finished": 21,
            "chapters_in_progress": 1,
            "words": 32000,
            "words_label": "32k",
            "words_exact_label": "32,000",
            "pages": 128,
            "pages_label": "128",
            "words_per_page": 250,
            "uncounted_chapters": 0,
            "stories": 3,
            "new_stories": 3,
            "finished_stories": 2,
            "listening_days": 19,
            "period_days": 351,
            "daily_average_label": "54s",
            "bookmarks": 1
          },
          "hours_comparison": {"value": "0.25×", "label": "Dune, unabridged", "detail": "≈ 21 hours"},
          "words_comparison": {"value": "0.34×", "label": "The Hobbit", "detail": "≈ 95,000 words"},
          "top_fictions": [
            {
              "id": 1,
              "title": "Mother of Learning",
              "author": "nobody103",
              "cover_url": null,
              "seconds": 12600.0,
              "time_label": "3h 30m",
              "chapters": 14,
              "share_percent": 66
            },
            {
              "id": 2,
              "title": "The Wandering Inn",
              "author": "pirateaba",
              "cover_url": null,
              "seconds": 5400.0,
              "time_label": "1h 30m",
              "chapters": 6,
              "share_percent": 28
            },
            {
              "id": 3,
              "title": "Super Supportive",
              "author": "Sleyca",
              "cover_url": null,
              "seconds": 1200.0,
              "time_label": "20m",
              "chapters": 1,
              "share_percent": 6
            }
          ],
          "top_authors": [
            {"name": "nobody103", "seconds": 12600.0, "time_label": "3h 30m", "stories": 1},
            {"name": "pirateaba", "seconds": 5400.0, "time_label": "1h 30m", "stories": 1},
            {"name": "Sleyca", "seconds": 1200.0, "time_label": "20m", "stories": 1}
          ],
          "top_tags": [
            {"name": "Fantasy", "share_percent": 94},
            {"name": "Time Loop", "share_percent": 66},
            {"name": "Slice of Life", "share_percent": 28},
            {"name": "Sci-fi", "share_percent": 6}
          ],
          "finished_fictions": [
            {"id": 1, "title": "Mother of Learning", "author": "nobody103"},
            {"id": 2, "title": "The Wandering Inn", "author": "pirateaba"}
          ],
          "months": [
            {
              "month": 1,
              "name": "January",
              "short": "Jan",
              "seconds": 900.0,
              "time_label": "15m",
              "chapters": 1,
              "future": false
            },
            {
              "month": 2,
              "name": "February",
              "short": "Feb",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 3,
              "name": "March",
              "short": "Mar",
              "seconds": 9000.0,
              "time_label": "2h 30m",
              "chapters": 10,
              "future": false
            },
            {
              "month": 4,
              "name": "April",
              "short": "Apr",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 5,
              "name": "May",
              "short": "May",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 6,
              "name": "June",
              "short": "Jun",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 7,
              "name": "July",
              "short": "Jul",
              "seconds": 3600.0,
              "time_label": "1h 0m",
              "chapters": 4,
              "future": false
            },
            {
              "month": 8,
              "name": "August",
              "short": "Aug",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 9,
              "name": "September",
              "short": "Sep",
              "seconds": 5400.0,
              "time_label": "1h 30m",
              "chapters": 6,
              "future": false
            },
            {
              "month": 10,
              "name": "October",
              "short": "Oct",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 11,
              "name": "November",
              "short": "Nov",
              "seconds": 300.0,
              "time_label": "5m",
              "chapters": 0,
              "future": false
            },
            {
              "month": 12,
              "name": "December",
              "short": "Dec",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            }
          ],
          "top_month": {"month": 3, "name": "March", "time_label": "2h 30m", "chapters": 10},
          "hours": [3600, 0, 0, 0, 0, 0, 0, 0, 0, 5400, 0, 0, 0, 300, 0, 0, 0, 0, 0, 0, 0, 900, 9000, 0],
          "weekdays": [2700, 2700, 1800, 1800, 1800, 2700, 5700],
          "persona": {
            "key": "evening_unwinder",
            "title": "Evening Unwinder",
            "description": "When the day was done, the story started: more of your listening wrapped up between six and midnight than at any other time.",
            "share_percent": 52,
            "peak_hour": 22,
            "peak_label": "10–11 pm",
            "weekend_percent": 44,
            "weekend_listener": true
          },
          "biggest_day": {"date": "2026-07-05", "date_label": "Sunday 5 July", "time_label": "1h 0m", "chapters": 4},
          "longest_streak": {
            "days": 10,
            "start": "2026-03-02",
            "end": "2026-03-11",
            "start_label": "Monday 2 March",
            "end_label": "Wednesday 11 March"
          },
          "binge": {
            "fiction_id": 1,
            "title": "Mother of Learning",
            "date": "2026-07-05",
            "date_label": "Sunday 5 July",
            "chapters": 4
          },
          "first_listen": {
            "fiction_id": 3,
            "title": "Super Supportive",
            "chapter_title": "Super Supportive 1",
            "date": "2026-01-03",
            "date_label": "Saturday 3 January"
          }
        }
    """.trimIndent()

    /** A year with nothing heard in it: the same keys, nothing in them. */
    val Empty = """
        {
          "api_version": 1,
          "year": 2024,
          "years": [2026],
          "timezone": "Europe/Copenhagen",
          "partial": false,
          "through": "2024-12-31",
          "through_label": "31 December",
          "generated_at": "2026-12-17T14:28:00.461301Z",
          "has_data": false,
          "marked": {"chapters": 0, "seconds": 0, "time_label": "0s"},
          "totals": {
            "seconds": 0.0,
            "minutes": 0,
            "minutes_label": "0",
            "hours_label": "0",
            "time_label": "0s",
            "chapters_finished": 0,
            "chapters_in_progress": 0,
            "words": 0,
            "words_label": "0",
            "words_exact_label": "0",
            "pages": 0,
            "pages_label": "0",
            "words_per_page": 250,
            "uncounted_chapters": 0,
            "stories": 0,
            "new_stories": 0,
            "finished_stories": 0,
            "listening_days": 0,
            "period_days": 366,
            "daily_average_label": "0s",
            "bookmarks": 0
          },
          "hours_comparison": null,
          "words_comparison": null,
          "top_fictions": [],
          "top_authors": [],
          "top_tags": [],
          "finished_fictions": [],
          "months": [
            {
              "month": 1,
              "name": "January",
              "short": "Jan",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 2,
              "name": "February",
              "short": "Feb",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 3,
              "name": "March",
              "short": "Mar",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 4,
              "name": "April",
              "short": "Apr",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 5,
              "name": "May",
              "short": "May",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 6,
              "name": "June",
              "short": "Jun",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 7,
              "name": "July",
              "short": "Jul",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 8,
              "name": "August",
              "short": "Aug",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 9,
              "name": "September",
              "short": "Sep",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 10,
              "name": "October",
              "short": "Oct",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 11,
              "name": "November",
              "short": "Nov",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            },
            {
              "month": 12,
              "name": "December",
              "short": "Dec",
              "seconds": 0.0,
              "time_label": "0s",
              "chapters": 0,
              "future": false
            }
          ],
          "top_month": null,
          "hours": [0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
          "weekdays": [0, 0, 0, 0, 0, 0, 0],
          "persona": null,
          "biggest_day": null,
          "longest_streak": {"days": 0, "start": null, "end": null, "start_label": null, "end_label": null},
          "binge": null,
          "first_listen": null
        }
    """.trimIndent()

    /** The server's web-story fixture, which deals all fourteen cards. */
    val WebFixture = """
        {
          "year": 2026,
          "years": [2026, 2025],
          "timezone": "Europe/Copenhagen",
          "partial": true,
          "through": "2026-12-16",
          "through_label": "16 December",
          "has_data": true,
          "marked": {"chapters": 3, "seconds": 1800, "time_label": "30m"},
          "totals": {
            "minutes": 1234,
            "minutes_label": "1,234",
            "hours_label": "21",
            "time_label": "20h 34m",
            "chapters_finished": 120,
            "chapters_in_progress": 2,
            "words": 300000,
            "words_label": "300k",
            "words_exact_label": "300,000",
            "pages": 1200,
            "pages_label": "1,200",
            "words_per_page": 250,
            "uncounted_chapters": 0,
            "stories": 4,
            "new_stories": 2,
            "finished_stories": 1,
            "listening_days": 80,
            "period_days": 350,
            "daily_average_label": "3m",
            "bookmarks": 5
          },
          "hours_comparison": {"value": "1.0×", "label": "Dune, unabridged", "detail": "≈ 21 hours"},
          "words_comparison": {"value": "3.2×", "label": "The Hobbit", "detail": "≈ 95,000 words"},
          "top_fictions": [
            {
              "id": 1,
              "title": "<img src=x onerror=\"alert(1)\">",
              "author": "A",
              "cover_url": "/cover/x.jpg",
              "seconds": 9000,
              "time_label": "2h 30m",
              "chapters": 40,
              "share_percent": 60
            },
            {
              "id": 2,
              "title": "Second",
              "author": "",
              "cover_url": null,
              "seconds": 6000,
              "time_label": "1h 40m",
              "chapters": 30,
              "share_percent": 40
            }
          ],
          "top_authors": [
            {"name": "A", "seconds": 9000, "time_label": "2h 30m", "stories": 2}
          ],
          "top_tags": [
            {"name": "Fantasy", "share_percent": 80}
          ],
          "finished_fictions": [],
          "months": [
            {
              "month": 1,
              "name": "January",
              "short": "Jan",
              "seconds": 100,
              "time_label": "1m",
              "chapters": 1,
              "future": false
            },
            {
              "month": 2,
              "name": "February",
              "short": "Feb",
              "seconds": 200,
              "time_label": "1m",
              "chapters": 2,
              "future": false
            },
            {
              "month": 3,
              "name": "March",
              "short": "Mar",
              "seconds": 300,
              "time_label": "1m",
              "chapters": 3,
              "future": false
            },
            {
              "month": 4,
              "name": "April",
              "short": "Apr",
              "seconds": 400,
              "time_label": "1m",
              "chapters": 4,
              "future": false
            },
            {
              "month": 5,
              "name": "May",
              "short": "May",
              "seconds": 500,
              "time_label": "1m",
              "chapters": 5,
              "future": false
            },
            {
              "month": 6,
              "name": "June",
              "short": "Jun",
              "seconds": 600,
              "time_label": "1m",
              "chapters": 6,
              "future": false
            },
            {
              "month": 7,
              "name": "July",
              "short": "Jul",
              "seconds": 700,
              "time_label": "1m",
              "chapters": 7,
              "future": false
            },
            {
              "month": 8,
              "name": "August",
              "short": "Aug",
              "seconds": 800,
              "time_label": "1m",
              "chapters": 8,
              "future": false
            },
            {
              "month": 9,
              "name": "September",
              "short": "Sep",
              "seconds": 900,
              "time_label": "1m",
              "chapters": 9,
              "future": false
            },
            {
              "month": 10,
              "name": "October",
              "short": "Oct",
              "seconds": 1000,
              "time_label": "1m",
              "chapters": 10,
              "future": false
            },
            {
              "month": 11,
              "name": "November",
              "short": "Nov",
              "seconds": 1100,
              "time_label": "1m",
              "chapters": 11,
              "future": false
            },
            {
              "month": 12,
              "name": "December",
              "short": "Dec",
              "seconds": 1200,
              "time_label": "1m",
              "chapters": 12,
              "future": false
            }
          ],
          "top_month": {"month": 12, "name": "December", "time_label": "20m", "chapters": 12},
          "hours": [0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 500],
          "weekdays": [1, 1, 1, 1, 1, 1, 1],
          "persona": {
            "key": "evening_unwinder",
            "title": "Evening Unwinder",
            "description": "d",
            "share_percent": 90,
            "peak_hour": 23,
            "peak_label": "11 pm–midnight",
            "weekend_percent": 30,
            "weekend_listener": false
          },
          "biggest_day": {"date": "2026-03-12", "date_label": "Thursday 12 March", "time_label": "4h", "chapters": 9},
          "longest_streak": {
            "days": 6,
            "start": "2026-03-10",
            "end": "2026-03-15",
            "start_label": "Tuesday 10 March",
            "end_label": "Sunday 15 March"
          },
          "binge": {
            "fiction_id": 1,
            "title": "Second",
            "date": "2026-03-12",
            "date_label": "Thursday 12 March",
            "chapters": 9
          },
          "first_listen": {
            "fiction_id": 2,
            "title": "Second",
            "chapter_title": "Prologue",
            "date": "2026-01-02",
            "date_label": "Friday 2 January"
          }
        }
    """.trimIndent()
}
