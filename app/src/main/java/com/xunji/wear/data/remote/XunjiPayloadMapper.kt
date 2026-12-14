package com.xunji.wear.data.remote

import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.SuperSetSubItem
import com.xunji.wear.data.model.WorkoutMovementItem
import com.xunji.wear.data.model.WorkoutPlan
import com.xunji.wear.data.model.WorkoutSession
import com.xunji.wear.data.model.WorkoutSetItem
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

data class TemplateSyncResult(
    val folderName: String?,
    val folderDeleted: Boolean,
    val plans: List<WorkoutPlan>,
    val deletedTemplateIds: List<String>,
    val templateVersions: Map<String, Int>
)

/**
 * Pure parser & serializer for Xunji Open API v2 payloads (both Agent Templates and Today Trains).
 * Follows `.agents/skills/template.md` and `.agents/skills/train.md`.
 */
object XunjiPayloadMapper {

    fun buildTemplateSyncRequest(templateVersions: Map<String, Int>): JsonObject =
        buildJsonObject {
            put("template_versions", buildJsonObject {
                templateVersions.forEach { (id, version) ->
                    put(id, version)
                }
            })
        }

    fun buildReadTrainsRequest(dateStr: String, includeFullData: Boolean = true): JsonObject =
        buildJsonObject {
            put("schema_version", "train_open_api_v2")
            put("datestr", dateStr)
            put("include_full_data", includeFullData)
        }

    /**
     * Builds the write-back request for `api_upsert_trains_for_llm_v2`.
     * - Only passes Chinese `name` (never internal `key`).
     * - Preserves `localid`, `start`, `end`, warmup tags, `restTime`/`warn_restTime`, and actual `restSeconds`.
     * - Maps supersets to `sets[].items[]` per official v2 spec.
     * - Does NOT write heart rate or calories (per user requirement).
     */
    fun buildUpsertTrainRequest(
        session: WorkoutSession,
        dryRun: Boolean = false
    ): JsonObject = buildJsonObject {
        put("schema_version", "train_open_api_v2")
        put("client_request_id", session.clientRequestId)
        put("dry_run", dryRun)
        put("include_full_data", true)
        put("res", buildJsonArray {
            add(buildJsonObject {
                put("datestr", session.dateStr)
                session.remoteLocalId?.let { put("localid", it) }
                put("title", session.title)
                put("start", session.startTimeMillis)
                put("end", session.endTimeMillis ?: System.currentTimeMillis())
                put("movements", buildJsonArray {
                    session.movements.take(15).forEach { movement ->
                        add(buildMovementJson(movement))
                    }
                })
            })
        })
    }

    private fun buildMovementJson(movement: WorkoutMovementItem): JsonObject = buildJsonObject {
        put("name", movement.name)
        movement.restTimeSeconds?.takeIf { it in 0..86400 }?.let { put("restTime", it) }
        movement.warmupRestTimeSeconds?.takeIf { it in 0..86400 }?.let { put("warn_restTime", it) }
        movement.difficulty?.takeIf { it in setOf("easy", "normal", "hard") }?.let {
            put("difficulty", it)
        }
        put("sets", buildJsonArray {
            movement.sets.take(20).forEach { set ->
                add(buildSetJson(set))
            }
        })
    }

    private fun buildSetJson(set: WorkoutSetItem): JsonObject = buildJsonObject {
        put("done", set.done)
        if (set.isSuperSetRound) {
            put("items", buildJsonArray {
                set.superSetItems.forEach { sub ->
                    add(buildJsonObject {
                        put("name", sub.name)
                        put("set", buildJsonObject {
                            put("done", set.done)
                            if (sub.weight.isNotBlank()) put("weight", sub.weight)
                            if (sub.unit.isNotBlank()) put("unit", sub.unit)
                            if (sub.reps.isNotBlank()) put("reps", sub.reps)
                            if (sub.selfWeight) put("selfWeight", true)
                            if (sub.weight.isBlank() && sub.reps.isBlank() && !sub.selfWeight) {
                                put("reps", "1")
                            }
                        })
                    })
                }
            })
        } else {
            if (set.weight.isNotBlank()) put("weight", set.weight)
            if (set.unit.isNotBlank()) put("unit", set.unit)
            if (set.reps.isNotBlank()) put("reps", set.reps)
            set.durationSeconds?.takeIf { it > 0 }?.let { put("duration_s", it) }
            if (set.selfWeight) put("selfWeight", true)
            if (set.isWarmup) put("setType", "热")
            if (set.rpe.isNotBlank()) put("rpe", set.rpe)
            // Ensure at least one metric field exists per v2 write-back rule
            if (set.weight.isBlank() && set.reps.isBlank() &&
                (set.durationSeconds == null || set.durationSeconds <= 0) && !set.selfWeight
            ) {
                put("reps", "1")
            }
        }
        set.actualRestSeconds?.takeIf { it > 0 }?.let { put("restSeconds", it) }
    }

    /**
     * Parses `POST /api_agent_templates_sync_for_llm_v2`.
     */
    fun parseTemplateSyncResponse(root: JsonObject, todayDateStr: String): TemplateSyncResult {
        val payload = root["res"]?.asObjectOrNull() ?: root
        val folderDeleted = payload.bool("folder_deleted") == true
        val folderName = payload["folder"]?.asObjectOrNull()?.str("name")

        val versionsMap = mutableMapOf<String, Int>()
        payload["template_versions"]?.asObjectOrNull()?.forEach { (k, v) ->
            v.asIntOrNull()?.let { versionsMap[k] = it }
        }

        val deletedIds = payload["deleted_template_ids"]?.asArrayOrNull()
            ?.mapNotNull { it.asStringOrNull() }
            .orEmpty()

        val templatesArray = payload["templates"]?.asArrayOrNull().orEmpty()
        val plans = templatesArray.mapNotNull { element ->
            val obj = element.asObjectOrNull() ?: return@mapNotNull null
            parseSingleTemplate(obj, todayDateStr, versionsMap)
        }

        return TemplateSyncResult(
            folderName = folderName,
            folderDeleted = folderDeleted,
            plans = plans,
            deletedTemplateIds = deletedIds,
            templateVersions = versionsMap
        )
    }

    private fun parseSingleTemplate(
        obj: JsonObject,
        todayDateStr: String,
        versionsMap: Map<String, Int>
    ): WorkoutPlan? {
        val templateId = obj.str("template_id")
            ?: obj.str("id")
            ?: obj.str("client_id")
            ?: return null
        val name = obj.str("name") ?: obj.str("title") ?: "未命名模版"
        val version = obj.int("version") ?: obj.int("base_version") ?: versionsMap[templateId]
        val color = obj.str("color")

        val movementsArray = obj["movements"]?.asArrayOrNull()
            ?: obj["movement"]?.asArrayOrNull()
            ?: emptyList()

        val movements = movementsArray.mapNotNull { mEl ->
            val mObj = mEl.asObjectOrNull() ?: return@mapNotNull null
            parseTemplateMovement(mObj)
        }

        return WorkoutPlan(
            id = "tpl:$templateId",
            sourceType = PlanSourceType.AGENT_TEMPLATE,
            title = name,
            dateStr = todayDateStr,
            templateId = templateId,
            templateVersion = version,
            accentColorHex = color,
            movements = movements
        )
    }

    private fun parseTemplateMovement(mObj: JsonObject): WorkoutMovementItem {
        val isSuperSet = mObj.bool("superset") == true || mObj["moves"] != null
        val name = mObj.str("name") ?: mObj.str("label") ?: "未命名动作"
        val restTime = mObj.int("restTime") ?: mObj.int("rest_time")
        val warmupRest = mObj.int("warn_restTime") ?: mObj.int("warmup_rest_time")

        if (isSuperSet && mObj["moves"] is JsonArray) {
            val rounds = mObj["moves"]!!.jsonArray.mapIndexed { roundIdx, roundEl ->
                val subItems = roundEl.asArrayOrNull().orEmpty().mapNotNull { subEl ->
                    val subObj = subEl.asObjectOrNull() ?: return@mapNotNull null
                    val subName = subObj.str("label") ?: subObj.str("name") ?: "子动作"
                    val setObj = subObj["sets"]?.asObjectOrNull() ?: subObj["set"]?.asObjectOrNull()
                    SuperSetSubItem(
                        name = subName,
                        weight = setObj?.str("weight").orEmpty(),
                        unit = setObj?.str("unit").orEmpty().ifBlank { "kg" },
                        reps = setObj?.str("reps").orEmpty(),
                        selfWeight = setObj?.bool("selfWeight") == true
                    )
                }
                WorkoutSetItem(
                    setIndex = roundIdx,
                    superSetItems = subItems
                )
            }
            return WorkoutMovementItem(
                name = name,
                isSuperSet = true,
                restTimeSeconds = restTime,
                warmupRestTimeSeconds = warmupRest,
                sets = rounds
            )
        }

        val sets = mObj["sets"]?.asArrayOrNull().orEmpty().mapIndexed { idx, sEl ->
            val sObj = sEl.asObjectOrNull()
            parseSetObject(idx, sObj)
        }
        return WorkoutMovementItem(
            name = name,
            isSuperSet = sets.any { it.isSuperSetRound },
            restTimeSeconds = restTime,
            warmupRestTimeSeconds = warmupRest,
            sets = sets
        )
    }

    /**
     * Parses `POST /api_trains_for_llm_v2`.
     * Core data resides in `res.trains`.
     */
    fun parseTrainsResponse(root: JsonObject, fallbackDateStr: String): List<WorkoutPlan> {
        val resObj = root["res"]?.asObjectOrNull()
        val trainsArray = resObj?.get("trains")?.asArrayOrNull()
            ?: root["trains"]?.asArrayOrNull()
            ?: root["res"]?.asArrayOrNull()
            ?: emptyList()

        return trainsArray.mapIndexedNotNull { idx, element ->
            val tObj = element.asObjectOrNull() ?: return@mapIndexedNotNull null
            val localId = tObj.long("localid")
            val dateStr = tObj.str("datestr") ?: fallbackDateStr
            val title = tObj.str("title")?.takeIf { it.isNotBlank() } ?: "今日训练 ${idx + 1}"
            val start = tObj.long("start")
            val movements = tObj["movements"]?.asArrayOrNull().orEmpty().mapNotNull { mEl ->
                val mObj = mEl.asObjectOrNull() ?: return@mapNotNull null
                // Skip pure cardio-only entries without sets
                if (mObj.bool("cardio") == true && mObj["sets"] == null) return@mapNotNull null
                parseTrainMovement(mObj)
            }

            if (movements.isEmpty()) return@mapIndexedNotNull null

            WorkoutPlan(
                id = "train:$dateStr:${localId ?: idx}",
                sourceType = PlanSourceType.TODAY_TRAIN,
                title = title,
                dateStr = dateStr,
                localId = localId,
                originalStartMillis = start,
                movements = movements
            )
        }
    }

    private fun parseTrainMovement(mObj: JsonObject): WorkoutMovementItem {
        val name = mObj.str("name") ?: mObj.str("label") ?: "未命名动作"
        val restTime = mObj.int("restTime")
        val warmupRest = mObj.int("warn_restTime")
        val difficulty = mObj.str("difficulty")
        val sets = mObj["sets"]?.asArrayOrNull().orEmpty().mapIndexed { idx, sEl ->
            parseSetObject(idx, sEl.asObjectOrNull())
        }
        return WorkoutMovementItem(
            name = name,
            isSuperSet = sets.any { it.isSuperSetRound },
            restTimeSeconds = restTime,
            warmupRestTimeSeconds = warmupRest,
            difficulty = difficulty,
            sets = sets
        )
    }

    private fun parseSetObject(index: Int, sObj: JsonObject?): WorkoutSetItem {
        if (sObj == null) return WorkoutSetItem(setIndex = index)
        val itemsArray = sObj["items"]?.asArrayOrNull()
        if (!itemsArray.isNullOrEmpty()) {
            val subItems = itemsArray.mapNotNull { itemEl ->
                val iObj = itemEl.asObjectOrNull() ?: return@mapNotNull null
                val subName = iObj.str("name") ?: iObj.str("label") ?: "子动作"
                val innerSet = iObj["set"]?.asObjectOrNull()
                SuperSetSubItem(
                    name = subName,
                    weight = innerSet?.str("weight").orEmpty(),
                    unit = innerSet?.str("unit").orEmpty().ifBlank { "kg" },
                    reps = innerSet?.str("reps").orEmpty(),
                    selfWeight = innerSet?.bool("selfWeight") == true
                )
            }
            return WorkoutSetItem(
                setIndex = index,
                done = sObj.bool("done") == true,
                actualRestSeconds = sObj.int("restSeconds"),
                superSetItems = subItems
            )
        }

        val setType = sObj.str("setType")
        return WorkoutSetItem(
            setIndex = index,
            weight = sObj.str("weight") ?: sObj.str("weight_kg") ?: "",
            unit = sObj.str("unit").orEmpty().ifBlank { "kg" },
            reps = sObj.str("reps").orEmpty(),
            durationSeconds = sObj.int("duration_s") ?: sObj.int("time"),
            selfWeight = sObj.bool("selfWeight") == true,
            isWarmup = setType == "热",
            done = sObj.bool("done") == true,
            actualRestSeconds = sObj.int("restSeconds"),
            rpe = sObj.str("rpe").orEmpty()
        )
    }

    fun extractRetryAfterMs(root: JsonObject?): Long? {
        if (root == null) return null
        return root.long("retry_after_ms")
            ?: root["res"]?.asObjectOrNull()?.long("retry_after_ms")
    }

    fun extractErrorMessage(root: JsonObject?): String? {
        if (root == null) return null
        return root.str("message") ?: root.str("error") ?: root.str("msg")
    }

    private fun JsonElement.asObjectOrNull(): JsonObject? = this as? JsonObject
    private fun JsonElement.asArrayOrNull(): JsonArray? = this as? JsonArray
    private fun JsonElement.asStringOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull
    private fun JsonElement.asIntOrNull(): Int? = (this as? JsonPrimitive)?.intOrNull

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() }

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull
}
