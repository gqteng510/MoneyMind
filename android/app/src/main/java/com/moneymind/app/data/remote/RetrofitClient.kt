package com.moneymind.app.data.remote

import android.content.Context
import com.moneymind.app.data.firebase.FirebaseRestClient
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

object RetrofitClient {
    private const val PREFS_NAME = "moneymind_fcm_prefs"
    private const val KEY_BACKEND_URL = "backend_base_url"
    const val DEFAULT_LOCAL_URL = "http://127.0.0.1:8000/"
    const val DEFAULT_CLOUD_URL = "https://moneymind-production-51efb14b.up.railway.app/"

    @Volatile
    private var currentBaseUrl: String = DEFAULT_CLOUD_URL

    @Volatile
    private var cachedService: MoneyMindApiService? = null

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BODY
    }

    private val ipv4FirstDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val all = Dns.SYSTEM.lookup(hostname)
            val v4 = all.filterIsInstance<Inet4Address>()
            val v6 = all.filterIsInstance<Inet6Address>()
            return if (v4.isNotEmpty()) v4 else v6
        }
    }

    private val authInterceptor = Interceptor { chain ->
        val token = FirebaseRestClient.currentSession?.idToken
        val req = if (!token.isNullOrBlank()) {
            chain.request().newBuilder()
                .header("Authorization", "Bearer $token")
                .build()
        } else {
            chain.request()
        }
        chain.proceed(req)
    }

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ipv4FirstDns)
            .retryOnConnectionFailure(true)
            .addInterceptor(authInterceptor)
            .addInterceptor(loggingInterceptor)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    val apiService: MoneyMindApiService
        get() = cachedService ?: synchronized(this) {
            cachedService ?: buildService(currentBaseUrl).also { cachedService = it }
        }

    fun getBaseUrl(): String = currentBaseUrl

    fun load(context: Context) {
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BACKEND_URL, DEFAULT_CLOUD_URL)
        currentBaseUrl = normalizeUrl(saved)
        cachedService = buildService(currentBaseUrl)
    }

    fun setBaseUrl(context: Context, rawUrl: String): String {
        val normalized = normalizeUrl(rawUrl)
        currentBaseUrl = normalized
        cachedService = buildService(normalized)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BACKEND_URL, normalized)
            .apply()
        return normalized
    }

    fun normalizeUrl(rawUrl: String?): String {
        val trimmed = (rawUrl ?: "").trim()
        if (trimmed.isBlank()) return DEFAULT_CLOUD_URL
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
    }

    private fun buildService(baseUrl: String): MoneyMindApiService {
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(MoneyMindApiService::class.java)
    }
}
