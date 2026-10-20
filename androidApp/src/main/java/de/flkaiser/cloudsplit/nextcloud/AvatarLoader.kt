package de.flkaiser.cloudsplit.nextcloud

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import de.flkaiser.cloudsplit.api.AccountTransport
import de.flkaiser.cloudsplit.api.RawResponse
import de.flkaiser.cloudsplit.link.NextcloudAccount
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import kotlin.time.Duration.Companion.days

/** Where a project's members' profile pictures come from. */
data class AvatarSource(val serverUrl: String, val accountName: String?)

/**
 * Loads profile pictures of Nextcloud users (`/index.php/avatar/{user}/{size}`), the same ones Nextcloud
 * and Cospend show. Only pictures the user uploaded are used: for everyone else Nextcloud generates a
 * letter avatar, and Cloudsplit's own initials in the member's color fit the app better.
 *
 * Projects joined with an account load them through the Files app, share links over plain HTTP
 * (Nextcloud serves avatars without login). Pictures are cached in memory and for a day on disk.
 */
class AvatarLoader(
    context: Context,
    private val httpClient: HttpClient,
    private val accountTransport: AccountTransport,
) {
    private val cacheDir = File(context.cacheDir, "avatars")
    /** Null values mean "no custom picture", wrapped because LruCache can't store null. */
    private val memory = LruCache<String, Result>(MEMORY_ENTRIES)
    private val locks = HashMap<String, Mutex>()

    private class Result(val bitmap: ImageBitmap?)

    /** The cached picture without waiting, if there is one in memory. */
    fun peek(source: AvatarSource, userId: String): ImageBitmap? = memory.get(key(source, userId))?.bitmap

    /** The user's custom profile picture, or null if there is none or it can't be loaded right now. */
    suspend fun load(source: AvatarSource, userId: String): ImageBitmap? {
        val key = key(source, userId)
        memory.get(key)?.let { return it.bitmap }
        val lock = synchronized(locks) { locks.getOrPut(key) { Mutex() } }
        return lock.withLock {
            memory.get(key)?.let { return@withLock it.bitmap }
            val result = withContext(Dispatchers.IO) { loadFromDisk(key) ?: loadFromServer(key, source, userId) }
            // Failures aren't cached: the server may be reachable again next time.
            result?.let { memory.put(key, it) }
            result?.bitmap
        }
    }

    /** Null if not cached or expired. */
    private fun loadFromDisk(key: String): Result? {
        val file = File(cacheDir, key)
        if (!file.exists() || System.currentTimeMillis() - file.lastModified() > CACHE_DURATION_MS) return null
        // An empty file records that the user has no custom picture.
        if (file.length() == 0L) return Result(null)
        return decode(file.readBytes())?.let { Result(it) }
    }

    private suspend fun loadFromServer(key: String, source: AvatarSource, userId: String): Result? {
        val path = "/index.php/avatar/${userId.encodeURLPathPart()}/$SERVER_SIZE"
        val response = try {
            when (source.accountName) {
                null -> {
                    val http = httpClient.get(source.serverUrl + path)
                    RawResponse(http.status.value, http.readRawBytes(), mapOf(CUSTOM_HEADER to (http.headers[CUSTOM_HEADER] ?: "")))
                }
                else -> accountTransport.execute(NextcloudAccount(source.accountName, source.serverUrl), HttpMethod.Get, path)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        val result = when {
            // 404 for users that don't exist (anymore).
            response.status == 404 -> Result(null)
            response.status != 200 -> return null
            response.header(CUSTOM_HEADER) != "1" -> Result(null)
            else -> Result(decode(response.body) ?: return null)
        }
        runCatching {
            cacheDir.mkdirs()
            File(cacheDir, key).writeBytes(if (result.bitmap == null) ByteArray(0) else response.body)
        }
        return result
    }

    /** Decodes at about [TARGET_SIZE_PX], so a 512 px picture doesn't sit in memory at full size. */
    private fun decode(bytes: ByteArray): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= TARGET_SIZE_PX) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }

    private fun key(source: AvatarSource, userId: String): String {
        val raw = "${source.accountName.orEmpty()}|${source.serverUrl}|$userId"
        return MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val CUSTOM_HEADER = "X-NC-IsCustomAvatar"
        /** Nextcloud only renders 64 and 512 px; 64 looks blurry at 40 dp. */
        const val SERVER_SIZE = 512
        const val TARGET_SIZE_PX = 160
        const val MEMORY_ENTRIES = 100
        val CACHE_DURATION_MS = 1.days.inWholeMilliseconds
    }
}
