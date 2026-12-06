package ru.portfolio.app.data.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class NetworkException(
    message: String,
    val code: Int? = null,
    cause: Throwable? = null
) : IOException(message, cause) {
    val retryable: Boolean
        get() = code == null || code == 408 || code == 429 || code in 500..599
}

object HttpFactory {
    const val USER_AGENT = "Portfolio/1.0 (Android; personal portfolio tracker; offline-first)"

    fun create(): OkHttpClient {
        val dispatcher = Dispatcher().apply {
            maxRequests = 2
            maxRequestsPerHost = 2
        }
        return OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .addInterceptor(
                Interceptor { chain ->
                    chain.proceed(
                        chain.request().newBuilder()
                            .header("User-Agent", USER_AGENT)
                            .header("Accept-Language", "ru,en;q=0.8")
                            .build()
                    )
                }
            )
            .build()
    }
}

object Urls {
    fun build(host: String, path: String, query: List<Pair<String, String>>): String {
        val builder = HttpUrl.Builder().scheme("https").host(host)
        for (segment in path.trim('/').split('/')) {
            if (segment.isNotEmpty()) builder.addPathSegment(segment)
        }
        if (path.endsWith("/")) builder.addPathSegment("")
        for ((key, value) in query) builder.addQueryParameter(key, value)
        return builder.build().toString()
    }
}

class RateLimiter(private val minIntervalMs: Long) {
    private val mutex = Mutex()
    private var started = false
    private var lastNanos = 0L

    suspend fun acquire() {
        mutex.withLock {
            if (started) {
                val elapsedMs = (System.nanoTime() - lastNanos) / 1_000_000L
                val wait = minIntervalMs - elapsedMs
                if (wait > 0) delay(wait)
            }
            lastNanos = System.nanoTime()
            started = true
        }
    }
}

suspend fun <T> softly(block: suspend () -> T): T? =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

private class Fetched(val bytes: ByteArray, val charset: Charset?)

class Http(private val client: OkHttpClient = HttpFactory.create()) {

    suspend fun getBytes(url: String, retries: Int = 1): ByteArray = fetch(url, retries).bytes

    suspend fun getString(
        url: String,
        retries: Int = 1,
        fallback: Charset = Charsets.UTF_8
    ): String {
        val fetched = fetch(url, retries)
        return String(fetched.bytes, fetched.charset ?: fallback)
    }

    private suspend fun fetch(url: String, retries: Int): Fetched {
        val request = Request.Builder().url(url).get().build()
        var attempt = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            try {
                val response = client.newCall(request).await()
                return withContext(Dispatchers.IO) {
                    response.use { r ->
                        if (!r.isSuccessful) {
                            throw NetworkException("HTTP ${r.code}", r.code)
                        }
                        val body = r.body
                        val charset = body?.contentType()?.charset()
                        Fetched(body?.bytes() ?: ByteArray(0), charset)
                    }
                }
            } catch (e: IOException) {
                val failure = e as? NetworkException
                    ?: NetworkException(e.message ?: "Ошибка сети", null, e)
                if (!failure.retryable || attempt >= retries) throw failure
            }
            attempt++
            delay(BACKOFF_MS * attempt)
        }
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { this@await.cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else response.close()
            }
        })
    }

    private companion object {
        const val BACKOFF_MS = 800L
    }
}
