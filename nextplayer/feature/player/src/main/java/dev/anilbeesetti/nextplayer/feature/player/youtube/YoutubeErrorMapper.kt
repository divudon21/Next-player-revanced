package dev.anilbeesetti.nextplayer.feature.player.youtube

import androidx.annotation.StringRes
import androidx.media3.datasource.HttpDataSource
import dev.anilbeesetti.nextplayer.core.ui.R as coreUiR
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import org.schabi.newpipe.extractor.exceptions.AccountTerminatedException
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor.YoutubeMusicPremiumContentException

class YoutubeExtractionException(
    val userMessage: String,
    @param:StringRes val messageRes: Int,
    cause: Throwable? = null,
    val isRetryable: Boolean = false,
) : Exception(
    userMessage,
    cause,
)

class YoutubeSourceIOException(
    val userMessage: String,
    @param:StringRes val messageRes: Int,
    cause: Throwable? = null,
) : IOException(
    userMessage,
    cause,
)

object YoutubeErrorMapper {

    fun map(
        error: Throwable,
        stringResolver: ((Int) -> String)? = null,
    ): YoutubeExtractionException {
        if (error is YoutubeExtractionException) return error

        val rootAndCauses = generateSequence(error) { it.cause }.toList()
        val matched = rootAndCauses.firstNotNullOfOrNull { cause ->
            classifySingle(
                cause = cause,
                stringResolver = stringResolver,
            )
        }
        if (matched != null) return matched

        val messageRes = coreUiR.string.youtube_error_parsing
        val fallbackMessage = resolveString(
            resId = messageRes,
            fallback = "Could not load playable YouTube streams from this link.",
            stringResolver = stringResolver,
        )
        return YoutubeExtractionException(
            userMessage = fallbackMessage,
            messageRes = messageRes,
            cause = error,
            isRetryable = false,
        )
    }

    fun isExpiredStreamError(error: Throwable): Boolean =
        generateSequence(error) { it.cause }.any { cause ->
            cause is HttpDataSource.InvalidResponseCodeException &&
                (cause.responseCode == HTTP_FORBIDDEN || cause.responseCode == HTTP_GONE)
        }

    fun resolveUserFriendlyMessage(error: Throwable?): String? {
        if (error == null) return null
        val causes = generateSequence(error) { it.cause }.toList()
        causes.firstNotNullOfOrNull { cause ->
            when (cause) {
                is YoutubeSourceIOException -> cause.userMessage
                is YoutubeExtractionException -> cause.userMessage
                else -> null
            }
        }?.let { return it }
        return error.message
    }

    private fun classifySingle(
        cause: Throwable,
        stringResolver: ((Int) -> String)?,
    ): YoutubeExtractionException? {
        return when (cause) {
            is YoutubeSourceIOException -> YoutubeExtractionException(
                userMessage = cause.userMessage,
                messageRes = cause.messageRes,
                cause = cause,
                isRetryable = false,
            )

            is AgeRestrictedContentException -> YoutubeExtractionException(
                userMessage = resolveString(
                    resId = coreUiR.string.youtube_error_age_restricted,
                    fallback = "This age-restricted YouTube video cannot be watched anonymously.",
                    stringResolver = stringResolver,
                ),
                messageRes = coreUiR.string.youtube_error_age_restricted,
                cause = cause,
            )

            is PrivateContentException -> YoutubeExtractionException(
                userMessage = resolveString(
                    resId = coreUiR.string.youtube_error_private,
                    fallback = "This YouTube video or playlist is private.",
                    stringResolver = stringResolver,
                ),
                messageRes = coreUiR.string.youtube_error_private,
                cause = cause,
            )

            is SignInConfirmNotBotException -> YoutubeExtractionException(
                userMessage = resolveString(
                    resId = coreUiR.string.youtube_error_bot_check,
                    fallback = "YouTube requested sign-in or bot verification on this " +
                        "connection. Try again later.",
                    stringResolver = stringResolver,
                ),
                messageRes = coreUiR.string.youtube_error_bot_check,
                cause = cause,
                isRetryable = true,
            )

            is ReCaptchaException -> YoutubeExtractionException(
                userMessage = resolveString(
                    resId = coreUiR.string.youtube_error_rate_limited,
                    fallback = "YouTube rate-limited this connection (HTTP 429). Try again later.",
                    stringResolver = stringResolver,
                ),
                messageRes = coreUiR.string.youtube_error_rate_limited,
                cause = cause,
                isRetryable = true,
            )

            is YoutubeMusicPremiumContentException,
            is PaidContentException,
            -> YoutubeExtractionException(
                userMessage = resolveString(
                    resId = coreUiR.string.youtube_error_premium_or_paid,
                    fallback = "This YouTube video requires Paid, Members-only, or Music Premium " +
                        "access.",
                    stringResolver = stringResolver,
                ),
                messageRes = coreUiR.string.youtube_error_premium_or_paid,
                cause = cause,
            )

            is GeographicRestrictionException -> YoutubeExtractionException(
                userMessage = resolveString(
                    resId = coreUiR.string.youtube_error_geo_blocked,
                    fallback = "This YouTube video is not available in your region.",
                    stringResolver = stringResolver,
                ),
                messageRes = coreUiR.string.youtube_error_geo_blocked,
                cause = cause,
            )

            is AccountTerminatedException,
            is ContentNotAvailableException,
            -> YoutubeExtractionException(
                userMessage = resolveString(
                    resId = coreUiR.string.youtube_error_unavailable,
                    fallback = "This YouTube video or channel is unavailable.",
                    stringResolver = stringResolver,
                ),
                messageRes = coreUiR.string.youtube_error_unavailable,
                cause = cause,
            )

            is UnknownHostException,
            is SocketTimeoutException,
            is SSLException,
            is IOException,
            -> YoutubeExtractionException(
                userMessage = resolveString(
                    resId = coreUiR.string.youtube_error_network,
                    fallback = "Could not reach YouTube. Check your internet connection and try " +
                        "again.",
                    stringResolver = stringResolver,
                ),
                messageRes = coreUiR.string.youtube_error_network,
                cause = cause,
                isRetryable = true,
            )

            is ParsingException -> YoutubeExtractionException(
                userMessage = resolveString(
                    resId = coreUiR.string.youtube_error_parsing,
                    fallback = "Could not load playable YouTube streams from this link.",
                    stringResolver = stringResolver,
                ),
                messageRes = coreUiR.string.youtube_error_parsing,
                cause = cause,
            )

            else -> null
        }
    }

    private fun resolveString(
        @StringRes resId: Int,
        fallback: String,
        stringResolver: ((Int) -> String)?,
    ): String = runCatching { stringResolver?.invoke(resId) }.getOrNull() ?: fallback

    private const val HTTP_FORBIDDEN = 403
    private const val HTTP_GONE = 410
}
