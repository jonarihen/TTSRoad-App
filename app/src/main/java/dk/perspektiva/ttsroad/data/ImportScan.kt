package dk.perspektiva.ttsroad.data

import com.squareup.moshi.Json

/** The one value of `import_scan` that means "nothing is being narrated yet". */
const val ImportScanPending = "pending"

/**
 * `GET /api/mobile/fictions/{id}/import-scan` (capability `import_scan`).
 *
 * How far the server has got with a book that was added with "remove repeated sections": it
 * downloads every chapter first, narrates nothing meanwhile, and only then starts converting. So
 * for the length of the download every chapter sits at "queued" with nothing moving, which looks
 * exactly like a stuck book — this is what there is to say instead.
 *
 * [total] and [downloaded] count chapters and are both zero unless [state] is `"pending"`. [total]
 * is also zero while the chapter list itself has not arrived.
 */
data class ImportScanResponse(
    @param:Json(name = "api_version") val apiVersion: Int = 1,
    @param:Json(name = "fiction_id") val fictionId: Int = 0,
    val state: String? = null,
    val total: Int = 0,
    val downloaded: Int = 0,
) {
    val isPending: Boolean
        get() = state == ImportScanPending
}

/**
 * What the book screen says while a book is being read before it is narrated.
 *
 * [progress] is null until the first answer arrives, and stays null on a failed poll — the fiction
 * payload has already said the scan is pending, so the note is shown either way and only the
 * numbers wait.
 */
fun importScanNote(progress: ImportScanResponse?): String {
    val total = progress?.total ?: 0
    val downloaded = (progress?.downloaded ?: 0).coerceIn(0, total)
    return when {
        progress == null ->
            "Reading the whole book before narrating any of it, to take out what every chapter repeats."

        total <= 0 ->
            "Waiting for the chapter list. Nothing is narrated until the whole book has been read."

        downloaded >= total ->
            "All $total chapters downloaded. Looking for sections every chapter repeats, then narration starts."

        else ->
            "Downloading the whole book before narrating any of it: $downloaded of $total chapters. " +
                "Repeated sections are taken out first."
    }
}
