package ai.antigem.data.websync.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.json.JSONArray
import org.json.JSONObject

/**
 * Result of executing a settings action or mutation from Web Sync.
 */
data class WebSyncActionResult(
    val ok: Boolean,
    val message: String? = null,
    val level: String = if (ok) "info" else "error",
    val openUrl: String? = null,
    val androidOnlyFallback: Boolean = false,
    val refreshPage: Boolean = true,
    /** The new value after a successful change, echoed back so the UI can update it without a full page refresh. */
    val updatedValue: Any? = null,
)

/**
 * Option entry for `select`, `checklist`, and form `select`/`checklist` fields.
 */
data class SettingOptionData(
    val value: String,
    val label: String,
    val description: String? = null
)

/**
 * Typed representation of a `SettingFormField` (optional convenience for callers using [WebSyncPageSchema.formField]).
 */
data class SettingFormField(
    val id: String,
    val label: String,
    val kind: String,
    val value: String? = null,
    val placeholder: String? = null,
    val options: List<SettingOptionData>? = null,
    val required: Boolean = false,
    val showWhenField: String? = null,
    val showWhenValues: List<String>? = null
)

/**
 * Modular handler for a cohesive subset of Web Sync settings pages.
 * All builders emit pure `kotlinx.serialization.json` objects so handlers are pure-JVM unit testable.
 */
interface SettingsPageHandler {
    val supportedPages: Set<String>

    fun supports(pageId: String): Boolean =
        pageId in supportedPages ||
            supportedPages.any { prefix ->
                prefix.endsWith(":*") && pageId.startsWith(prefix.removeSuffix(":*"))
            } ||
            (pageId.contains(':') && pageId.substringBefore(':') in supportedPages)

    suspend fun buildPage(pageId: String): JsonObject?

    suspend fun handleAction(
        pageId: String,
        itemId: String,
        rowId: String?,
        actionId: String?,
        values: JsonObject?
    ): WebSyncActionResult

    suspend fun handleChange(
        pageId: String,
        itemId: String,
        rowId: String?,
        value: JsonElement?
    ): WebSyncActionResult
}

/**
 * Pure-JVM JSON builders strictly matching `web-sync-ui/shared/protocol.ts` and
 * `web-sync-ui/webview/src/components/Settings.tsx`.
 */
object WebSyncPageSchema {

    val VALID_SETTING_ITEM_KINDS: Set<String> = setOf(
        "toggle",
        "checklist",
        "select",
        "text",
        "info",
        "button",
        "list",
        "cli",
        "page",
        "quota",
        "modelGroups",
        "presets"
    )

    fun page(
        id: String,
        title: String,
        sections: List<JsonObject>,
        loading: Boolean = false,
        error: String? = null
    ): JsonObject = buildJsonObject {
        put("id", id)
        put("title", title)
        put("sections", buildJsonArray { sections.forEach { add(it) } })
        if (loading) put("loading", true)
        if (error != null) put("error", error)
    }

    fun section(
        id: String,
        title: String,
        items: List<JsonObject>,
        description: String? = null,
        agent: String? = null
    ): JsonObject = buildJsonObject {
        put("id", id)
        put("title", title)
        if (description != null) put("description", description)
        if (agent != null) put("agent", agent)
        put("items", buildJsonArray { items.forEach { add(it) } })
    }

    fun infoItem(
        id: String,
        label: String,
        value: String,
        tone: String? = null,
        description: String? = null
    ): JsonObject = buildJsonObject {
        put("kind", "info")
        put("id", id)
        put("label", label)
        put("value", value)
        if (tone != null) put("tone", tone)
        if (description != null) put("description", description)
    }

    fun pageItem(
        id: String,
        label: String,
        description: String? = null,
        icon: String? = null,
        badge: String? = null
    ): JsonObject = buildJsonObject {
        put("kind", "page")
        put("id", id)
        put("label", label)
        if (description != null) put("description", description)
        if (icon != null) put("icon", icon)
        if (badge != null) put("badge", badge)
    }

    fun toggleItem(
        id: String,
        label: String,
        value: Boolean,
        description: String? = null,
        disabled: Boolean = false
    ): JsonObject = buildJsonObject {
        put("kind", "toggle")
        put("id", id)
        put("label", label)
        if (description != null) put("description", description)
        put("value", value)
        if (disabled) put("disabled", true)
    }

    fun selectItem(
        id: String,
        label: String,
        value: String,
        options: List<SettingOptionData>,
        description: String? = null,
        disabled: Boolean = false
    ): JsonObject = buildJsonObject {
        put("kind", "select")
        put("id", id)
        put("label", label)
        if (description != null) put("description", description)
        put("value", value)
        put("options", optionsArray(options))
        if (disabled) put("disabled", true)
    }

    fun checklistItem(
        id: String,
        label: String,
        values: List<String>,
        options: List<SettingOptionData>,
        description: String? = null,
        disabled: Boolean = false
    ): JsonObject = buildJsonObject {
        put("kind", "checklist")
        put("id", id)
        put("label", label)
        if (description != null) put("description", description)
        put("values", buildJsonArray { values.forEach { add(JsonPrimitive(it)) } })
        put("options", optionsArray(options))
        if (disabled) put("disabled", true)
    }

    fun textItem(
        id: String,
        label: String,
        value: String,
        description: String? = null,
        placeholder: String? = null,
        multiline: Boolean = false,
        rows: Int? = null,
        code: Boolean = false,
        disabled: Boolean = false
    ): JsonObject = buildJsonObject {
        put("kind", "text")
        put("id", id)
        put("label", label)
        if (description != null) put("description", description)
        put("value", value)
        if (placeholder != null) put("placeholder", placeholder)
        if (multiline) put("multiline", true)
        if (disabled) put("disabled", true)
        if (rows != null) put("rows", rows)
        if (code) put("code", true)
    }

    fun buttonItem(
        id: String,
        label: String,
        description: String? = null,
        style: String = "default",
        confirm: String? = null,
        form: List<JsonObject>? = null,
        disabled: Boolean = false
    ): JsonObject = buildJsonObject {
        put("kind", "button")
        put("id", id)
        put("label", label)
        if (description != null) put("description", description)
        put("style", style)
        if (confirm != null) put("confirm", confirm)
        if (form != null) put("form", buildJsonArray { form.forEach { add(it) } })
        if (disabled) put("disabled", true)
    }

    fun listItem(
        id: String,
        label: String,
        rows: List<JsonObject>,
        description: String? = null,
        emptyText: String? = null,
        addLabel: String? = null,
        addForm: List<JsonObject>? = null,
        display: String? = null,
        searchTitle: String? = null,
        accent: String? = null,
        icon: String? = null
    ): JsonObject = buildJsonObject {
        put("kind", "list")
        put("id", id)
        put("label", label)
        if (description != null) put("description", description)
        put("rows", buildJsonArray { rows.forEach { add(it) } })
        if (emptyText != null) put("emptyText", emptyText)
        if (addLabel != null) put("addLabel", addLabel)
        if (addForm != null) put("addForm", buildJsonArray { addForm.forEach { add(it) } })
        if (display != null) put("display", display)
        if (searchTitle != null) put("searchTitle", searchTitle)
        if (accent != null) put("accent", accent)
        if (icon != null) put("icon", icon)
    }

    fun listRow(
        id: String,
        title: String,
        subtitle: String? = null,
        status: String? = null,
        statusTone: String? = null,
        toggle: Boolean? = null,
        actions: List<JsonObject>? = null
    ): JsonObject = buildJsonObject {
        put("id", id)
        put("title", title)
        if (subtitle != null) put("subtitle", subtitle)
        if (status != null) put("status", status)
        if (statusTone != null) put("statusTone", statusTone)
        if (toggle != null) put("toggle", toggle)
        if (actions != null) put("actions", buildJsonArray { actions.forEach { add(it) } })
    }

    fun rowAction(
        id: String,
        label: String,
        danger: Boolean = false,
        confirm: String? = null,
        form: List<JsonObject>? = null
    ): JsonObject = buildJsonObject {
        put("id", id)
        put("label", label)
        if (danger) put("danger", true)
        if (confirm != null) put("confirm", confirm)
        if (form != null) put("form", buildJsonArray { form.forEach { add(it) } })
    }

    fun formField(field: SettingFormField): JsonObject = formField(
        id = field.id,
        label = field.label,
        kind = field.kind,
        value = field.value,
        placeholder = field.placeholder,
        options = field.options,
        required = field.required,
        showWhenField = field.showWhenField,
        showWhenValues = field.showWhenValues
    )

    fun formField(
        id: String,
        label: String,
        kind: String,
        value: String? = null,
        placeholder: String? = null,
        options: List<SettingOptionData>? = null,
        required: Boolean = false,
        showWhenField: String? = null,
        showWhenValues: List<String>? = null
    ): JsonObject = buildJsonObject {
        put("id", id)
        put("label", label)
        put("kind", kind)
        if (placeholder != null) put("placeholder", placeholder)
        if (value != null) put("value", value)
        if (options != null) put("options", optionsArray(options))
        if (required) put("required", true)
        if (showWhenField != null && showWhenValues != null) {
            put("showWhen", buildJsonObject {
                put("field", showWhenField)
                put("values", buildJsonArray { showWhenValues.forEach { add(JsonPrimitive(it)) } })
            })
        }
    }

    fun cliJob(
        kind: String,
        running: Boolean,
        ok: Boolean? = null,
        exitCode: Int? = null,
        log: String? = null
    ): JsonObject = buildJsonObject {
        put("kind", kind)
        put("running", running)
        if (ok != null) put("ok", ok)
        if (exitCode != null) put("exitCode", exitCode)
        if (log != null) put("log", log)
    }

    fun cliAction(
        id: String,
        label: String,
        style: String = "default",
        confirm: String? = null,
        disabled: Boolean = false,
        busy: Boolean = false
    ): JsonObject = buildJsonObject {
        put("id", id)
        put("label", label)
        put("style", style)
        if (confirm != null) put("confirm", confirm)
        if (disabled) put("disabled", true)
        if (busy) put("busy", true)
    }

    fun cliItem(
        id: String,
        label: String,
        state: String,
        version: String? = null,
        path: String? = null,
        message: String? = null,
        job: JsonObject? = null,
        actions: List<JsonObject> = emptyList(),
        refreshId: String? = null,
        note: String? = null
    ): JsonObject = buildJsonObject {
        put("kind", "cli")
        put("id", id)
        put("label", label)
        put("state", state)
        if (version != null) put("version", version)
        if (path != null) put("path", path)
        if (message != null) put("message", message)
        if (job != null) put("job", job)
        put("actions", buildJsonArray { actions.forEach { add(it) } })
        if (refreshId != null) put("refreshId", refreshId)
        if (note != null) put("note", note)
    }

    fun quotaWindow(
        label: String,
        remaining: Double,
        resetText: String? = null,
        text: String? = null
    ): JsonObject = buildJsonObject {
        put("label", label)
        put("remaining", remaining)
        if (resetText != null) put("resetText", resetText)
        if (text != null) put("text", text)
    }

    fun quotaGroup(
        name: String,
        windows: List<JsonObject>
    ): JsonObject = buildJsonObject {
        put("name", name)
        put("windows", buildJsonArray { windows.forEach { add(it) } })
    }

    fun quotaItem(
        id: String,
        label: String,
        groups: List<JsonObject>
    ): JsonObject = buildJsonObject {
        put("kind", "quota")
        put("id", id)
        put("label", label)
        put("groups", buildJsonArray { groups.forEach { add(it) } })
    }

    fun modelGroupModel(
        id: String,
        name: String,
        on: Boolean,
        detail: String? = null
    ): JsonObject = buildJsonObject {
        put("id", id)
        put("name", name)
        if (detail != null) put("detail", detail)
        put("on", on)
    }

    fun modelGroup(
        id: String,
        name: String,
        on: Boolean,
        models: List<JsonObject>
    ): JsonObject = buildJsonObject {
        put("id", id)
        put("name", name)
        put("on", on)
        put("models", buildJsonArray { models.forEach { add(it) } })
    }

    fun modelGroupsItem(
        id: String,
        label: String,
        groups: List<JsonObject>,
        description: String? = null,
        emptyText: String? = null,
        accent: String? = null
    ): JsonObject = buildJsonObject {
        put("kind", "modelGroups")
        put("id", id)
        put("label", label)
        if (description != null) put("description", description)
        if (emptyText != null) put("emptyText", emptyText)
        if (accent != null) put("accent", accent)
        put("groups", buildJsonArray { groups.forEach { add(it) } })
    }

    fun presetTile(
        id: String,
        name: String,
        subtitle: String,
        icon: String,
        accent: String? = null,
        added: Boolean = false,
        disabled: Boolean = false,
        form: List<JsonObject>? = null
    ): JsonObject = buildJsonObject {
        put("id", id)
        put("name", name)
        put("subtitle", subtitle)
        put("icon", icon)
        if (accent != null) put("accent", accent)
        if (added) put("added", true)
        if (disabled) put("disabled", true)
        if (form != null) put("form", buildJsonArray { form.forEach { add(it) } })
    }

    fun presetsItem(
        id: String,
        label: String,
        tiles: List<JsonObject>,
        description: String? = null
    ): JsonObject = buildJsonObject {
        put("kind", "presets")
        put("id", id)
        put("label", label)
        if (description != null) put("description", description)
        put("tiles", buildJsonArray { tiles.forEach { add(it) } })
    }

    fun androidOnly(feature: String, detail: String): WebSyncActionResult = WebSyncActionResult(
        ok = false,
        message = "$feature is only available in the AntiGem Android app: $detail",
        level = "info",
        androidOnlyFallback = true,
        refreshPage = false
    )

    private fun optionsArray(options: List<SettingOptionData>): JsonArray = buildJsonArray {
        options.forEach { opt ->
            add(buildJsonObject {
                put("value", opt.value)
                put("label", opt.label)
                if (opt.description != null) put("description", opt.description)
            })
        }
    }
}

fun JsonObject.toOrgJson(): JSONObject = JSONObject(toString())

fun JSONObject.toKxJsonObject(): JsonObject = runCatching {
    val raw = toString()
    if (raw.isBlank() || raw == "null") buildJsonObject {}
    else Json.parseToJsonElement(raw).jsonObject
}.getOrElse { buildJsonObject {} }

fun Any?.toKxJsonElement(): JsonElement = when (this) {
    null, JSONObject.NULL -> JsonNull
    is JsonElement -> this
    is Boolean -> JsonPrimitive(this)
    is Number -> JsonPrimitive(this)
    is String -> JsonPrimitive(this)
    is JSONObject -> toKxJsonObject()
    is JSONArray -> runCatching {
        val raw = toString()
        if (raw.isBlank() || raw == "null") buildJsonArray {}
        else Json.parseToJsonElement(raw).jsonArray
    }.getOrElse { buildJsonArray {} }
    is Iterable<*> -> buildJsonArray { forEach { add(it.toKxJsonElement()) } }
    is Array<*> -> buildJsonArray { forEach { add(it.toKxJsonElement()) } }
    is Map<*, *> -> buildJsonObject {
        for ((k, v) in this@toKxJsonElement) {
            if (k != null) put(k.toString(), v.toKxJsonElement())
        }
    }
    else -> JsonPrimitive(toString())
}

/** Converts a kotlinx.serialization `JsonElement` to a JVM type safe to put into an `org.json.JSONObject`. */
fun JsonElement?.toJvmAny(): Any? = when (this) {
    null, JsonNull -> null
    is JsonPrimitive -> when {
        contentOrNull != null -> contentOrNull
        booleanOrNull != null -> booleanOrNull
        else -> (contentOrNull ?: toString()).toDoubleOrNull() ?: toString()
    }
    is JsonObject -> JSONObject(toString())
    is JsonArray -> JSONArray(toString())
    else -> toString()
}
