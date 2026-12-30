package com.moneymind.app.data.firebase

import com.google.firebase.FirebaseApp
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * Direct Firebase Auth & Cloud Firestore REST client using an IPv4-first DNS resolver.
 * Prevents 10s+ hangs ("client is offline") on dual-stack mobile/Wi-Fi networks where
 * IPv6 routing to googleapis.com is blackholed while IPv4 works normally.
 */
object FirebaseRestClient {

    data class AuthSession(
        val uid: String,
        val idToken: String,
        val email: String,
        val refreshToken: String = "",
        val emailVerified: Boolean = false
    )

    class AuthException(val code: String, message: String) : Exception(message)

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val gson = Gson()

    @Volatile
    var currentSession: AuthSession? = null
        private set

    @Volatile
    var pendingVerificationSession: AuthSession? = null
        private set

    fun clearSession() {
        currentSession = null
        pendingVerificationSession = null
    }

    fun moveSessionToPendingVerification(session: AuthSession) {
        currentSession = null
        pendingVerificationSession = session
    }

    fun promotePendingVerificationSession(session: AuthSession) {
        pendingVerificationSession = null
        currentSession = session
    }

    private val ipv4FirstDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val all = Dns.SYSTEM.lookup(hostname)
            val v4 = all.filterIsInstance<Inet4Address>()
            val v6 = all.filterIsInstance<Inet6Address>()
            return if (v4.isNotEmpty()) v4 else v6
        }
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ipv4FirstDns)
            .retryOnConnectionFailure(true)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private fun projectId(): String =
        try {
            FirebaseApp.getInstance().options.projectId ?: "loginregister-34c03"
        } catch (_: Exception) {
            "loginregister-34c03"
        }

    private fun apiKey(): String =
        try {
            FirebaseApp.getInstance().options.apiKey
        } catch (_: Exception) {
            ""
        }

    // ── Firebase Auth REST API ────────────────────────────────────────────────

    suspend fun signUp(email: String, password: String): AuthSession = withContext(Dispatchers.IO) {
        val payload = mapOf(
            "email" to email,
            "password" to password,
            "returnSecureToken" to true
        )
        val obj = postAuth("accounts:signUp", payload)
        val session = AuthSession(
            uid = obj.get("localId")?.asString ?: "usr_${System.currentTimeMillis()}",
            idToken = obj.get("idToken")?.asString ?: "",
            email = email,
            refreshToken = obj.get("refreshToken")?.asString ?: "",
            emailVerified = false
        )
        currentSession = session
        session
    }

    suspend fun signIn(email: String, password: String): AuthSession = withContext(Dispatchers.IO) {
        val payload = mapOf(
            "email" to email,
            "password" to password,
            "returnSecureToken" to true
        )
        val obj = postAuth("accounts:signInWithPassword", payload)
        val idToken = obj.get("idToken")?.asString ?: ""
        val verified = if (idToken.isNotBlank()) lookupEmailVerified(idToken) else false
        val session = AuthSession(
            uid = obj.get("localId")?.asString ?: "usr_${email.hashCode()}",
            idToken = idToken,
            email = email,
            refreshToken = obj.get("refreshToken")?.asString ?: "",
            emailVerified = verified
        )
        currentSession = session
        session
    }

    suspend fun sendEmailVerification(idToken: String) = withContext(Dispatchers.IO) {
        postAuth(
            "accounts:sendOobCode",
            mapOf(
                "requestType" to "VERIFY_EMAIL",
                "idToken" to idToken
            )
        )
    }

    suspend fun sendPasswordResetEmail(email: String) = withContext(Dispatchers.IO) {
        postAuth(
            "accounts:sendOobCode",
            mapOf(
                "requestType" to "PASSWORD_RESET",
                "email" to email
            )
        )
    }

    suspend fun lookupEmailVerified(idToken: String): Boolean = withContext(Dispatchers.IO) {
        val obj = postAuth("accounts:lookup", mapOf("idToken" to idToken))
        val users = obj.getAsJsonArray("users")
        if (users != null && users.size() > 0) {
            users[0].asJsonObject.get("emailVerified")?.asBoolean ?: false
        } else {
            false
        }
    }

    private data class RefreshedTokenResult(
        val idToken: String,
        val refreshToken: String,
        val userId: String
    )

    suspend fun refreshPendingSessionAndCheckVerified(): AuthSession = withContext(Dispatchers.IO) {
        val pending = pendingVerificationSession
            ?: throw AuthException("NO_PENDING_SESSION", "Please sign in again to check your verification status.")
        val refreshed = if (pending.refreshToken.isNotBlank()) {
            refreshIdToken(pending.refreshToken)
        } else {
            RefreshedTokenResult(pending.idToken, pending.refreshToken, pending.uid)
        }
        val verified = lookupEmailVerified(refreshed.idToken)
        val updated = pending.copy(
            idToken = refreshed.idToken,
            refreshToken = refreshed.refreshToken.ifBlank { pending.refreshToken },
            emailVerified = verified
        )
        pendingVerificationSession = updated
        updated
    }

    suspend fun restoreSessionFromRefreshToken(
        uid: String,
        email: String,
        refreshToken: String
    ): AuthSession? = withContext(Dispatchers.IO) {
        if (uid.isBlank() || refreshToken.isBlank() || email.isBlank()) return@withContext null
        val refreshed = refreshIdToken(refreshToken)
        if (refreshed.userId.isNotBlank() && refreshed.userId != uid) {
            return@withContext null
        }
        val verified = lookupEmailVerified(refreshed.idToken)
        if (!verified) return@withContext null
        val session = AuthSession(
            uid = uid,
            idToken = refreshed.idToken,
            email = email.trim().lowercase(),
            refreshToken = refreshed.refreshToken.ifBlank { refreshToken },
            emailVerified = true
        )
        currentSession = session
        session
    }

    private fun refreshIdToken(refreshToken: String): RefreshedTokenResult {
        val key = apiKey()
        val url = "https://securetoken.googleapis.com/v1/token?key=$key"
        val formBody = gson.toJson(
            mapOf(
                "grant_type" to "refresh_token",
                "refresh_token" to refreshToken
            )
        ).toRequestBody(jsonMediaType)
        val req = Request.Builder().url(url).post(formBody).build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val json = if (raw.isNotBlank()) JsonParser.parseString(raw).asJsonObject else JsonObject()
            if (!resp.isSuccessful) {
                val errMsg = json.getAsJsonObject("error")?.get("message")?.asString ?: "TOKEN_REFRESH_FAILED"
                throw AuthException(errMsg, mapAuthError(errMsg))
            }
            val newIdToken = json.get("id_token")?.asString
                ?: throw AuthException("TOKEN_REFRESH_FAILED", "Unable to refresh session token.")
            val newRefreshToken = json.get("refresh_token")?.asString ?: refreshToken
            val userId = json.get("user_id")?.asString ?: ""
            return RefreshedTokenResult(newIdToken, newRefreshToken, userId)
        }
    }

    suspend fun updatePassword(idToken: String, newPassword: String): AuthSession = withContext(Dispatchers.IO) {
        val payload = mapOf(
            "idToken" to idToken,
            "password" to newPassword,
            "returnSecureToken" to true
        )
        val obj = postAuth("accounts:update", payload)
        val session = AuthSession(
            uid = obj.get("localId")?.asString ?: (currentSession?.uid ?: ""),
            idToken = obj.get("idToken")?.asString ?: idToken,
            email = currentSession?.email ?: ""
        )
        currentSession = session
        session
    }

    suspend fun deleteAuthUser(idToken: String) = withContext(Dispatchers.IO) {
        postAuth("accounts:delete", mapOf("idToken" to idToken))
        currentSession = null
    }

    private fun postAuth(action: String, payload: Map<String, Any>): JsonObject {
        val key = apiKey()
        val url = "https://identitytoolkit.googleapis.com/v1/$action?key=$key"
        val body = gson.toJson(payload).toRequestBody(jsonMediaType)
        val req = Request.Builder().url(url).post(body).build()

        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val json = if (raw.isNotBlank()) JsonParser.parseString(raw).asJsonObject else JsonObject()
            if (!resp.isSuccessful) {
                val errMsg = json.getAsJsonObject("error")?.get("message")?.asString ?: "AUTH_ERROR"
                throw AuthException(errMsg, mapAuthError(errMsg))
            }
            return json
        }
    }

    private fun mapAuthError(rawCode: String): String {
        val code = rawCode.substringBefore(" :").trim()
        return when (code) {
            "EMAIL_EXISTS" -> "This email is already registered in Firebase Authentication. Please login instead."
            "WEAK_PASSWORD" -> "Password is too weak. Please use at least 6 characters."
            "INVALID_EMAIL" -> "Please enter a valid email address."
            "INVALID_LOGIN_CREDENTIALS", "INVALID_PASSWORD" ->
                "Incorrect password. Please verify your credentials and try again."
            "EMAIL_NOT_FOUND" ->
                "Account not found in Firebase. Please register a new account first."
            "USER_DISABLED" -> "This account has been disabled."
            "TOO_MANY_ATTEMPTS_TRY_LATER" ->
                "Too many verification requests. Please wait a minute and try again."
            "OPERATION_NOT_ALLOWED" -> "Email/Password sign-in is disabled in Firebase Console."
            else -> rawCode
        }
    }

    // ── Cloud Firestore REST API ──────────────────────────────────────────────

    private fun firestoreBaseUrl(): HttpUrl.Builder =
        HttpUrl.Builder()
            .scheme("https")
            .host("firestore.googleapis.com")
            .addPathSegment("v1")
            .addPathSegment("projects")
            .addPathSegment(projectId())
            .addPathSegment("databases")
            .addPathSegment("(default)")
            .addPathSegment("documents")

    private fun Request.Builder.withAuthHeader(includeAuth: Boolean): Request.Builder {
        if (includeAuth) {
            val token = currentSession?.idToken
            if (!token.isNullOrBlank()) {
                header("Authorization", "Bearer $token")
            }
        }
        return this
    }

    private inline fun <T> executeFirestore(
        crossinline buildRequest: (includeAuth: Boolean) -> Request,
        crossinline handleResponse: (code: Int, rawBody: String) -> T
    ): T {
        var lastIo: IOException? = null
        for (attempt in 0..1) {
            try {
                val req = buildRequest(true)
                client.newCall(req).execute().use { resp ->
                    val code = resp.code
                    val raw = resp.body?.string().orEmpty()
                    if (code == 401 && !currentSession?.idToken.isNullOrBlank()) {
                        // Retry once without stale/expired bearer token
                        client.newCall(buildRequest(false)).execute().use { retryResp ->
                            return handleResponse(retryResp.code, retryResp.body?.string().orEmpty())
                        }
                    }
                    return handleResponse(code, raw)
                }
            } catch (e: IOException) {
                lastIo = e
            }
        }
        throw lastIo ?: IOException("Firestore request failed")
    }

    suspend fun getDocument(collection: String, docId: String): JsonObject? = withContext(Dispatchers.IO) {
        val url = firestoreBaseUrl()
            .addPathSegment(collection)
            .addPathSegment(docId)
            .addQueryParameter("key", apiKey())
            .build()

        executeFirestore(
            buildRequest = { includeAuth ->
                Request.Builder().url(url).get().withAuthHeader(includeAuth).build()
            },
            handleResponse = { code, raw ->
                if (code == 404) null
                else if (code !in 200..299) {
                    throw Exception(extractFirestoreError(raw, "Firestore read failed ($code)"))
                } else if (raw.isBlank()) null
                else JsonParser.parseString(raw).asJsonObject
            }
        )
    }

    /**
     * Atomically creates a Firestore document only if it does not already exist
     * (`currentDocument.exists=false`), preventing duplicate or accidental overwrites.
     * Returns true if created, false if the document already existed (HTTP 409).
     */
    suspend fun createDocumentIfAbsent(
        collection: String,
        docId: String,
        fields: Map<String, Any?>
    ): Boolean = withContext(Dispatchers.IO) {
        val urlBuilder = firestoreBaseUrl()
            .addPathSegment(collection)
            .addPathSegment(docId)
            .addQueryParameter("currentDocument.exists", "false")
            .addQueryParameter("key", apiKey())
        val url = urlBuilder.build()
        val payloadStr = JsonObject().apply { add("fields", encodeFields(fields)) }.toString()

        executeFirestore(
            buildRequest = { includeAuth ->
                Request.Builder()
                    .url(url)
                    .patch(payloadStr.toRequestBody(jsonMediaType))
                    .withAuthHeader(includeAuth)
                    .build()
            },
            handleResponse = { code, raw ->
                when {
                    code == 409 -> false
                    code in 200..299 -> true
                    else -> throw IOException(extractFirestoreError(raw, "Firestore write failed ($code)"))
                }
            }
        )
    }

    suspend fun setDocument(
        collection: String,
        docId: String,
        fields: Map<String, Any?>,
        updateMaskFields: List<String>? = null
    ) = withContext(Dispatchers.IO) {
        val urlBuilder = firestoreBaseUrl()
            .addPathSegment(collection)
            .addPathSegment(docId)
            .addQueryParameter("key", apiKey())
        updateMaskFields?.forEach { field ->
            urlBuilder.addQueryParameter("updateMask.fieldPaths", field)
        }
        val url = urlBuilder.build()
        val payloadStr = JsonObject().apply { add("fields", encodeFields(fields)) }.toString()

        executeFirestore(
            buildRequest = { includeAuth ->
                Request.Builder()
                    .url(url)
                    .patch(payloadStr.toRequestBody(jsonMediaType))
                    .withAuthHeader(includeAuth)
                    .build()
            },
            handleResponse = { code, raw ->
                if (code !in 200..299) {
                    throw Exception(extractFirestoreError(raw, "Firestore write failed ($code)"))
                }
            }
        )
    }

    suspend fun deleteDocument(collection: String, docId: String) = withContext(Dispatchers.IO) {
        val url = firestoreBaseUrl()
            .addPathSegment(collection)
            .addPathSegment(docId)
            .addQueryParameter("key", apiKey())
            .build()

        executeFirestore(
            buildRequest = { includeAuth ->
                Request.Builder().url(url).delete().withAuthHeader(includeAuth).build()
            },
            handleResponse = { code, raw ->
                if (code != 404 && code !in 200..299) {
                    throw Exception(extractFirestoreError(raw, "Firestore delete failed ($code)"))
                }
            }
        )
    }

    suspend fun queryCollection(
        collection: String,
        filters: List<Pair<String, String>>
    ): List<JsonObject> = withContext(Dispatchers.IO) {
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("firestore.googleapis.com")
            .addPathSegment("v1")
            .addPathSegment("projects")
            .addPathSegment(projectId())
            .addPathSegment("databases")
            .addPathSegment("(default)")
            .addPathSegment("documents:runQuery")
            .addQueryParameter("key", apiKey())
            .build()

        val filterObjs = filters.map { (field, value) ->
            JsonObject().apply {
                add("fieldFilter", JsonObject().apply {
                    add("field", JsonObject().apply { addProperty("fieldPath", field) })
                    addProperty("op", "EQUAL")
                    add("value", JsonObject().apply { addProperty("stringValue", value) })
                })
            }
        }

        val whereClause = if (filterObjs.size == 1) {
            filterObjs.first()
        } else {
            JsonObject().apply {
                add("compositeFilter", JsonObject().apply {
                    addProperty("op", "AND")
                    add("filters", JsonArray().apply { filterObjs.forEach { add(it) } })
                })
            }
        }

        val queryStr = JsonObject().apply {
            add("structuredQuery", JsonObject().apply {
                add("from", JsonArray().apply {
                    add(JsonObject().apply { addProperty("collectionId", collection) })
                })
                add("where", whereClause)
            })
        }.toString()

        executeFirestore(
            buildRequest = { includeAuth ->
                Request.Builder()
                    .url(url)
                    .post(queryStr.toRequestBody(jsonMediaType))
                    .withAuthHeader(includeAuth)
                    .build()
            },
            handleResponse = { code, raw ->
                if (code !in 200..299) {
                    throw Exception(extractFirestoreError(raw, "Firestore query failed ($code)"))
                }
                if (raw.isBlank()) return@executeFirestore emptyList()
                val arr = JsonParser.parseString(raw).asJsonArray
                arr.mapNotNull { el ->
                    if (!el.isJsonObject) return@mapNotNull null
                    val obj = el.asJsonObject
                    val docEl = obj.get("document")
                    if (docEl != null && docEl.isJsonObject) docEl.asJsonObject else null
                }
            }
        )
    }

    // ── Field Encoding / Decoding Helpers ─────────────────────────────────────

    private fun encodeFields(map: Map<String, Any?>): JsonObject {
        val fieldsObj = JsonObject()
        for ((k, v) in map) {
            val wrapped = JsonObject()
            when (v) {
                null -> wrapped.add("nullValue", com.google.gson.JsonNull.INSTANCE)
                is String -> wrapped.addProperty("stringValue", v)
                is Boolean -> wrapped.addProperty("booleanValue", v)
                is Int -> wrapped.addProperty("integerValue", v.toString())
                is Long -> wrapped.addProperty("integerValue", v.toString())
                is Double -> wrapped.addProperty("doubleValue", v)
                is Float -> wrapped.addProperty("doubleValue", v.toDouble())
                else -> wrapped.addProperty("stringValue", v.toString())
            }
            fieldsObj.add(k, wrapped)
        }
        return fieldsObj
    }

    fun docId(doc: JsonObject): String {
        val nameEl = doc.get("name")
        return if (nameEl != null && nameEl.isJsonPrimitive) nameEl.asString.substringAfterLast("/") else ""
    }

    fun fieldsOf(doc: JsonObject): JsonObject {
        val fEl = doc.get("fields")
        return if (fEl != null && fEl.isJsonObject) fEl.asJsonObject else JsonObject()
    }

    fun getString(fields: JsonObject, key: String): String? {
        val fieldEl = fields.get(key)
        if (fieldEl == null || !fieldEl.isJsonObject) return null
        val valEl = fieldEl.asJsonObject.get("stringValue")
        return if (valEl != null && valEl.isJsonPrimitive) valEl.asString else null
    }

    fun getDouble(fields: JsonObject, key: String): Double? {
        val fieldEl = fields.get(key)
        if (fieldEl == null || !fieldEl.isJsonObject) return null
        val v = fieldEl.asJsonObject
        val dblEl = v.get("doubleValue")
        if (dblEl != null && dblEl.isJsonPrimitive) {
            return runCatching { dblEl.asDouble }.getOrNull()
        }
        val intEl = v.get("integerValue")
        if (intEl != null && intEl.isJsonPrimitive) {
            return intEl.asString.toDoubleOrNull()
        }
        return null
    }

    fun getBoolean(fields: JsonObject, key: String): Boolean? {
        val fieldEl = fields.get(key)
        if (fieldEl == null || !fieldEl.isJsonObject) return null
        val boolEl = fieldEl.asJsonObject.get("booleanValue")
        return if (boolEl != null && boolEl.isJsonPrimitive) {
            runCatching { boolEl.asBoolean }.getOrNull()
        } else {
            null
        }
    }

    private fun extractFirestoreError(raw: String, fallback: String): String {
        return try {
            val obj = JsonParser.parseString(raw).asJsonObject
            obj.getAsJsonObject("error")?.get("message")?.asString ?: fallback
        } catch (_: Exception) {
            fallback
        }
    }
}
