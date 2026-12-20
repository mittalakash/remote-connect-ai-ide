package com.remoteconnect.aiide.data.remote

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.remoteconnect.aiide.data.local.AccountEntity
import com.remoteconnect.aiide.data.local.ConversationEntity
import com.remoteconnect.aiide.data.local.DeviceEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class PairingCodeResult(
    val code: String,
    val accountEmail: String,
    val expiresAt: Long,
)

data class RemoteServerConfig(
    val relayUrl: String,
    val minAppVersion: String,
    val announcement: String,
)

data class HistoryEntry(
    val id: Long,
    val deviceId: String,
    val provider: String,
    val method: String,
    val promptText: String?,
    val inputMode: String,
    val ok: Boolean,
    val summary: String?,
    val createdAt: String,
)

data class ChatMessage(
    val role: String,
    val text: String,
    val createdAt: String,
)

data class ProjectInfo(
    val id: String,
    val name: String,
    val folderPath: String,
)

data class CreateProjectResult(
    val name: String,
    val folderPath: String,
    val note: String,
)

data class ModelOption(
    val id: String,
    val label: String,
)

data class WorkspaceInfo(
    val name: String,
    val folderPath: String,
)

class RelayApiClient {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val gson = Gson()
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun toWsUrl(baseUrl: String, accountEmail: String): String {
        val clean = baseUrl.trim().trimEnd('/')
        val wsBase = when {
            clean.startsWith("https://") -> "wss://" + clean.removePrefix("https://")
            clean.startsWith("http://") -> "ws://" + clean.removePrefix("http://")
            clean.startsWith("wss://") || clean.startsWith("ws://") -> clean
            else -> "wss://$clean"
        }
        return "$wsBase/ws/client?accountEmail=${enc(accountEmail)}"
    }

    suspend fun healthCheck(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("${baseUrl.trimEnd('/')}/health").get().build()
        http.newCall(req).execute().use { it.isSuccessful }
    }

    suspend fun fetchRemoteConfig(baseUrl: String): RemoteServerConfig = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("${baseUrl.trimEnd('/')}/api/config").get().build()
        http.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("HTTP ${resp.code}: $raw")
            val obj = gson.fromJson(raw, JsonObject::class.java)
            RemoteServerConfig(
                relayUrl = obj.get("relayUrl")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty(),
                minAppVersion = obj.get("minAppVersion")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty(),
                announcement = obj.get("announcement")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty(),
            )
        }
    }

    suspend fun upsertAccount(baseUrl: String, email: String, displayName: String): Unit =
        withContext(Dispatchers.IO) {
            val body = JsonObject().apply {
                addProperty("email", email)
                addProperty("displayName", displayName)
            }
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/accounts")
                .post(body.toString().toRequestBody(jsonType))
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string().orEmpty()}")
            }
        }

    suspend fun fetchAccounts(baseUrl: String): List<AccountEntity> = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("${baseUrl.trimEnd('/')}/api/accounts").get().build()
        http.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("HTTP ${resp.code}: $raw")
            val obj = gson.fromJson(raw, JsonObject::class.java)
            val arr = obj.getAsJsonArray("accounts") ?: JsonArray()
            arr.mapNotNull { el ->
                val item = el.asJsonObject
                val email = item.get("email")?.asString ?: return@mapNotNull null
                AccountEntity(
                    email = email,
                    displayName = item.get("displayName")?.asString ?: email.substringBefore("@"),
                    avatarColorHex = item.get("avatarColor")?.asString ?: "#1A73E8",
                    deviceCount = item.get("deviceCount")?.asInt ?: 0,
                    onlineCount = item.get("onlineCount")?.asInt ?: 0,
                )
            }
        }
    }

    suspend fun fetchDevices(baseUrl: String, accountEmail: String): List<DeviceEntity> =
        withContext(Dispatchers.IO) {
            val url = "${baseUrl.trimEnd('/')}/api/devices?accountEmail=${enc(accountEmail)}"
            val req = Request.Builder().url(url).get().build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}: $raw")
                val obj = gson.fromJson(raw, JsonObject::class.java)
                val arr = obj.getAsJsonArray("devices") ?: JsonArray()
                arr.map { parseDevice(it.asJsonObject) }
            }
        }

    suspend fun createPairingCode(baseUrl: String, accountEmail: String): PairingCodeResult =
        withContext(Dispatchers.IO) {
            val body = JsonObject().apply { addProperty("accountEmail", accountEmail) }
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/pairing-codes")
                .post(body.toString().toRequestBody(jsonType))
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}: $raw")
                val obj = gson.fromJson(raw, JsonObject::class.java)
                PairingCodeResult(
                    code = obj.get("code").asString,
                    accountEmail = obj.get("accountEmail").asString,
                    expiresAt = obj.get("expiresAt").asLong,
                )
            }
        }

    suspend fun renameDevice(baseUrl: String, deviceId: String, newName: String): DeviceEntity =
        withContext(Dispatchers.IO) {
            val body = JsonObject().apply { addProperty("displayName", newName) }
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/devices/${enc(deviceId)}")
                .patch(body.toString().toRequestBody(jsonType))
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}: $raw")
                val obj = gson.fromJson(raw, JsonObject::class.java)
                parseDevice(obj.getAsJsonObject("device"))
            }
        }

    suspend fun deleteDevice(baseUrl: String, deviceId: String): Unit =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/devices/${enc(deviceId)}")
                .delete()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string().orEmpty()}")
            }
        }

    suspend fun callRpc(
        baseUrl: String,
        deviceId: String,
        provider: String,
        method: String,
        payload: JsonObject,
        inputMode: String = "text",
    ): JsonObject = withContext(Dispatchers.IO) {
        val body = JsonObject().apply {
            addProperty("provider", provider)
            addProperty("method", method)
            add("payload", payload)
            addProperty("inputMode", inputMode)
        }
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/devices/${enc(deviceId)}/rpc")
            .post(body.toString().toRequestBody(jsonType))
            .build()
        http.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error(extractError(raw, resp.code))
            val obj = gson.fromJson(raw, JsonObject::class.java)
            obj.getAsJsonObject("data") ?: JsonObject()
        }
    }

    suspend fun listConversations(baseUrl: String, deviceId: String, includeArchived: Boolean): List<ConversationEntity> {
        val payload = JsonObject().apply {
            addProperty("pageSize", 100)
            addProperty("includeArchived", includeArchived)
            addProperty("fetchAll", true)
        }
        val data = callRpc(baseUrl, deviceId, "antigravity", "ListConversations", payload)
        val arr = data.getAsJsonArray("conversations") ?: JsonArray()
        return arr.mapNotNull { parseConversation(deviceId, it.asJsonObject) }
    }

    suspend fun getConversationTranscript(
        baseUrl: String,
        deviceId: String,
        conversationId: String,
        limit: Int = 80,
    ): List<ChatMessage> {
        val payload = JsonObject().apply {
            addProperty("conversationId", conversationId)
            addProperty("limit", limit)
        }
        val data = callRpc(baseUrl, deviceId, "antigravity", "GetConversationTranscript", payload)
        val arr = data.getAsJsonArray("messages") ?: JsonArray()
        return arr.mapNotNull { el ->
            val o = el.asJsonObject
            val text = o.get("text")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            if (text.isBlank()) return@mapNotNull null
            ChatMessage(
                role = o.get("role")?.asString ?: "assistant",
                text = text,
                createdAt = o.get("createdAt")?.asString.orEmpty(),
            )
        }
    }

    suspend fun listProjects(baseUrl: String, deviceId: String): List<ProjectInfo> {
        val data = callRpc(baseUrl, deviceId, "antigravity", "ListProjects", JsonObject())
        val arr = data.getAsJsonArray("projects") ?: JsonArray()
        return arr.mapNotNull { el ->
            val o = el.asJsonObject
            val id = o.get("id")?.asString ?: return@mapNotNull null
            val name = o.get("name")?.asString ?: return@mapNotNull null
            ProjectInfo(
                id = id,
                name = name,
                folderPath = o.get("folderPath")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
            )
        }
    }

    suspend fun createProjectFolder(
        baseUrl: String,
        deviceId: String,
        name: String,
        parentDir: String,
    ): CreateProjectResult {
        val payload = JsonObject().apply {
            addProperty("name", name.trim())
            if (parentDir.isNotBlank()) addProperty("parentDir", parentDir.trim())
        }
        val data = callRpc(baseUrl, deviceId, "antigravity", "CreateProjectFolder", payload)
        return CreateProjectResult(
            name = data.get("name")?.asString ?: name.trim(),
            folderPath = data.get("folderPath")?.asString.orEmpty(),
            note = data.get("note")?.asString.orEmpty(),
        )
    }

    suspend fun listModels(baseUrl: String, deviceId: String): List<ModelOption> {
        val data = callRpc(baseUrl, deviceId, "antigravity", "ListModels", JsonObject())
        val arr = data.getAsJsonArray("models") ?: JsonArray()
        return arr.mapNotNull { el ->
            val o = el.asJsonObject
            val id = o.get("id")?.asString ?: return@mapNotNull null
            val label = o.get("label")?.asString ?: id
            ModelOption(id = id, label = label)
        }
    }

    suspend fun sendMessage(
        baseUrl: String,
        deviceId: String,
        conversationId: String,
        text: String,
        modelId: String,
        inputMode: String,
    ) {
        val payload = JsonObject().apply {
            addProperty("conversationId", conversationId)
            addProperty("text", text.trim())
            if (modelId.isNotBlank()) addProperty("model", modelId)
        }
        callRpc(baseUrl, deviceId, "antigravity", "SendMessage", payload, inputMode = inputMode)
    }

    suspend fun listEditorWorkspaces(baseUrl: String, deviceId: String, provider: String): List<WorkspaceInfo> {
        val data = callRpc(baseUrl, deviceId, provider, "ListWorkspaces", JsonObject())
        val arr = data.getAsJsonArray("workspaces") ?: JsonArray()
        return arr.mapNotNull { el ->
            val o = el.asJsonObject
            val folder = o.get("folderPath")?.asString ?: return@mapNotNull null
            WorkspaceInfo(name = o.get("name")?.asString ?: folder, folderPath = folder)
        }
    }

    suspend fun openEditorWorkspace(baseUrl: String, deviceId: String, provider: String, folderPath: String) {
        val payload = JsonObject().apply { addProperty("folderPath", folderPath) }
        callRpc(baseUrl, deviceId, provider, "OpenWorkspace", payload)
    }

    suspend fun runClaudePrompt(baseUrl: String, deviceId: String, prompt: String, inputMode: String): String {
        val payload = JsonObject().apply { addProperty("prompt", prompt.trim()) }
        val data = callRpc(baseUrl, deviceId, "claude", "CreatePrompt", payload, inputMode = inputMode)
        return data.get("output")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
    }

    suspend fun fetchHistory(baseUrl: String, accountEmail: String): List<HistoryEntry> =
        withContext(Dispatchers.IO) {
            val url = "${baseUrl.trimEnd('/')}/api/history?accountEmail=${enc(accountEmail)}&limit=60"
            val req = Request.Builder().url(url).get().build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}: $raw")
                val obj = gson.fromJson(raw, JsonObject::class.java)
                val arr = obj.getAsJsonArray("history") ?: JsonArray()
                arr.map { el ->
                    val o = el.asJsonObject
                    HistoryEntry(
                        id = o.get("id").asLong,
                        deviceId = o.get("deviceId").asString,
                        provider = o.get("provider").asString,
                        method = o.get("method").asString,
                        promptText = o.get("promptText")?.takeIf { !it.isJsonNull }?.asString,
                        inputMode = o.get("inputMode")?.asString ?: "text",
                        ok = o.get("ok")?.asBoolean ?: false,
                        summary = o.get("summary")?.takeIf { !it.isJsonNull }?.asString,
                        createdAt = o.get("createdAt")?.asString.orEmpty(),
                    )
                }
            }
        }

    fun openPresenceSocket(
        baseUrl: String,
        accountEmail: String,
        onSnapshot: (List<DeviceEntity>) -> Unit,
        onDeviceUpdate: (DeviceEntity) -> Unit,
        onDeviceDeleted: (String) -> Unit,
        onConnectionChanged: (Boolean) -> Unit,
    ): WebSocket {
        val req = Request.Builder().url(toWsUrl(baseUrl, accountEmail)).build()
        return http.newWebSocket(
            req,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    onConnectionChanged(true)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching {
                        val obj = gson.fromJson(text, JsonObject::class.java)
                        when (obj.get("t")?.asString) {
                            "snapshot" -> {
                                val arr = obj.getAsJsonArray("devices") ?: JsonArray()
                                onSnapshot(arr.map { parseDevice(it.asJsonObject) })
                            }
                            "device_update", "device_paired" -> {
                                obj.getAsJsonObject("device")?.let { onDeviceUpdate(parseDevice(it)) }
                            }
                            "device_deleted" -> {
                                obj.get("deviceId")?.asString?.let(onDeviceDeleted)
                            }
                        }
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    onConnectionChanged(false)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    onConnectionChanged(false)
                }
            },
        )
    }

    private fun extractError(raw: String, code: Int): String = runCatching {
        gson.fromJson(raw, JsonObject::class.java).get("detail")?.asString ?: "HTTP $code"
    }.getOrDefault("HTTP $code")

    private fun parseDevice(obj: JsonObject): DeviceEntity {
        val provs = obj.getAsJsonArray("providers")?.map { it.asString } ?: listOf("antigravity")
        return DeviceEntity(
            id = obj.get("id").asString,
            accountEmail = obj.get("accountEmail").asString,
            hostname = obj.get("hostname")?.asString ?: "PC",
            displayName = obj.get("displayName")?.asString ?: "PC",
            osPlatform = obj.get("osPlatform")?.asString ?: "unknown",
            online = obj.get("online")?.asBoolean ?: false,
            antigravityRunning = obj.get("antigravityRunning")?.asBoolean ?: false,
            activeCount = obj.get("activeCount")?.asInt ?: 0,
            totalCount = obj.get("totalCount")?.asInt ?: 0,
            providersCsv = provs.joinToString(","),
            lastSeenAt = obj.get("lastSeenAt")?.asString.orEmpty(),
        )
    }

    fun parseConversation(deviceId: String, obj: JsonObject): ConversationEntity? {
        val id = obj.get("id")?.asString ?: return null
        val meta = obj.getAsJsonObject("metadata") ?: JsonObject()
        val ann = obj.getAsJsonObject("annotations") ?: JsonObject()
        val state = obj.getAsJsonObject("state") ?: JsonObject()
        val summary = state.get("summary")?.asString.orEmpty()
        val title = ann.get("title")?.asString?.takeIf { it.isNotBlank() }
            ?: summary.take(48).ifBlank { "Conversation" }
        val projectId = meta.get("projectId")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        val projectName = meta.get("projectName")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        return ConversationEntity(
            id = id,
            deviceId = deviceId,
            projectId = projectId,
            projectName = projectName,
            title = title,
            summary = summary,
            runState = state.get("runState")?.asString ?: "RUN_STATE_IDLE",
            pinned = ann.get("pinned")?.asBoolean ?: false,
            starred = ann.get("starred")?.asBoolean ?: false,
            archived = ann.get("archived")?.asBoolean ?: false,
            updateTime = state.get("updateTime")?.asString.orEmpty(),
        )
    }
}
