package com.delfan.tv.data.oskolkhan

import com.delfan.tv.domain.repository.StreamResolver
import com.delfan.tv.domain.repository.StreamSource

/**
 * Resolves media through the verified OskolKhan files endpoint:
 * GET /Ca8d5/UserStuff/GetFilesV2/{id} returns protobuf FileV2 entries.
 * The reference player builds the stream URL as base + "/" + file.urn.
 */
class OskolKhanStreamResolver(private val client: OskolKhanApiClient) : StreamResolver {

    override suspend fun resolve(
        mediaId: String,
        episodeId: String?,
        preferredStreamId: String?,
    ): Result<StreamSource?> = try {
        val files = client.filesV2(mediaId).allFiles
        if (files.isEmpty()) {
            Result.failure(OskolKhanApiException.Server("برای این عنوان هیچ لینک پخشی از سرور اسکول‌خان دریافت نشد."))
        } else {
            val wanted = preferredStreamId ?: episodeId
            val file = if (wanted != null) {
                files.firstOrNull { it.id.toString() == wanted || it.episode == wanted }
            } else {
                files.firstOrNull()
            }
            if (file == null) {
                Result.failure(OskolKhanApiException.Server("کیفیت یا قسمت انتخاب شده در دسترس نیست."))
            } else if (file.urn.isBlank()) {
                Result.failure(OskolKhanApiException.Server("هیچ لینک پخش آنلاین مجاز برای این عنوان وجود ندارد."))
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
