package com.delfan.tv.data.oskolkhan

import com.delfan.tv.domain.repository.StreamResolver
import com.delfan.tv.domain.repository.StreamSource

/**
 * Resolves media through the verified OskolKhan files endpoint:
 * GET /UserStuff/GetFilesV2/{id} returns protobuf FileV2 entries.
 *
 * Live testing from outside Iran returns only the trailers group (YouTube
 * URLs). Those entries are trailers, not playable media streams, so they are
 * rejected here instead of being passed to Media3 as invalid URLs.
 */
class OskolKhanStreamResolver(private val client: OskolKhanApiClient) : StreamResolver {

    override suspend fun resolve(
        mediaId: String,
        episodeId: String?,
        preferredStreamId: String?,
    ): Result<StreamSource?> = try {
        val files = client.filesV2(mediaId).allFiles
        val playable = files.filter { it.urn.isNotBlank() && !OskolKhanProtocol.isExternalHttpUrl(it.urn) }
        if (playable.isEmpty()) {
            val hasTrailer = files.any { OskolKhanProtocol.isExternalHttpUrl(it.urn) }
            val message = if (hasTrailer) {
                "سرور اسکول‌خان برای این عنوان فقط تریلر (یوتیوب) برگرداند و لینک پخش کامل در دسترس نیست."
            } else {
                "برای این عنوان هیچ لینک پخشی از سرور اسکول‌خان دریافت نشد."
            }
            Result.failure(OskolKhanApiException.Server(message))
        } else {
            val wanted = preferredStreamId ?: episodeId
            val file = if (wanted != null) {
                playable.firstOrNull { it.id.toString() == wanted || it.episode == wanted }
            } else {
                playable.firstOrNull()
            }
            if (file == null) {
                Result.failure(OskolKhanApiException.Server("کیفیت یا قسمت انتخاب شده در دسترس نیست."))
            } else {
                Result.success(
                    StreamSource.Remote(
                        url = OskolKhanProtocol.mediaUrl(client.baseUrl(), file.urn),
                        label = file.label,
                    )
                )
            }
        }
    } catch (e: OskolKhanApiException) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(OskolKhanApiException.Parse())
    }
}
