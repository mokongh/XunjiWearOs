package com.xunji.wear.data.remote

import com.xunji.wear.data.model.PlanSourceType
import com.xunji.wear.data.model.SuperSetSubItem
import com.xunji.wear.data.model.WorkoutHealthSummary
import com.xunji.wear.data.model.WorkoutMovementItem
import com.xunji.wear.data.model.WorkoutSession
import com.xunji.wear.data.model.WorkoutSetItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XunjiPayloadMapperTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parseTemplateSyncResponse_handlesStandardAndSupersetMovements() {
        val raw = """
            {
              "folder": { "name": "我的增肌模版" },
              "folder_deleted": false,
              "template_versions": { "tpl_1": 3 },
              "deleted_template_ids": ["tpl_old"],
              "templates": [
                {
                  "template_id": "tpl_1",
                  "name": "推 A",
                  "version": 3,
                  "movement": [
                    {
                      "label": "杠铃卧推",
                      "restTime": 90,
                      "warn_restTime": 45,
                      "sets": [
                        { "weight": "20", "reps": "10", "unit": "kg", "setType": "热" },
                        { "weight": "60", "reps": "8", "unit": "kg" }
                      ]
                    },
                    {
                      "key": "internal_ss_key",
                      "superset": true,
                      "label": "推拉组合",
                      "moves": [
                        [
                          { "key": "benchpress", "label": "杠铃卧推", "sets": { "weight": "40", "reps": "10", "unit": "kg" } },
                          { "key": "weight_pullup", "label": "引体向上", "sets": { "reps": "8", "unit": "kg", "selfWeight": true } }
                        ]
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val root = json.decodeFromString<JsonObject>(raw)
        val result = XunjiPayloadMapper.parseTemplateSyncResponse(root, "2026-12-09")

        assertFalse(result.folderDeleted)
        assertEquals("我的增肌模版", result.folderName)
        assertEquals(listOf("tpl_old"), result.deletedTemplateIds)
        assertEquals(1, result.plans.size)

        val plan = result.plans.first()
        assertEquals(PlanSourceType.AGENT_TEMPLATE, plan.sourceType)
        assertEquals(2, plan.movements.size)
        assertTrue(plan.movements[0].sets[0].isWarmup)
        assertEquals(90, plan.movements[0].restTimeSeconds)
        assertEquals(45, plan.movements[0].warmupRestTimeSeconds)

        val superset = plan.movements[1]
        assertTrue(superset.isSuperSet)
        assertEquals(1, superset.sets.size)
        assertEquals(2, superset.sets[0].superSetItems.size)
        assertEquals("杠铃卧推", superset.sets[0].superSetItems[0].name)
        assertTrue(superset.sets[0].superSetItems[1].selfWeight)
    }

    @Test
    fun parseTrainsResponse_parsesTodayTrainsAndRestSettings() {
        val raw = """
            {
              "res": {
                "trains": [
                  {
                    "datestr": "2026-12-09",
                    "localid": 123456,
                    "title": "胸部训练",
                    "start": 1744010000000,
                    "movements": [
                      {
                        "name": "杠铃卧推",
                        "restTime": 120,
                        "warn_restTime": 60,
                        "sets": [
                          { "done": true, "weight": "20", "unit": "kg", "reps": "10", "setType": "热" },
                          { "done": false, "weight": "60", "unit": "kg", "reps": "8" }
                        ]
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val root = json.decodeFromString<JsonObject>(raw)
        val plans = XunjiPayloadMapper.parseTrainsResponse(root, "2026-12-09")

        assertEquals(1, plans.size)
        assertEquals(123456L, plans[0].localId)
        assertEquals(1, plans[0].completedSets)
        assertEquals(2, plans[0].totalSets)
        assertEquals(120, plans[0].movements[0].restTimeSeconds)
    }

    @Test
    fun buildUpsertTrainRequest_omitsInternalKeyAndHeartRateAndMapsSupersetItems() {
        val session = WorkoutSession(
            sessionId = "s-1",
            planId = "tpl:1",
            sourceType = PlanSourceType.AGENT_TEMPLATE,
            title = "推拉日",
            dateStr = "2026-12-09",
            remoteLocalId = 999L,
            startTimeMillis = 1_700_000_000_000L,
            endTimeMillis = 1_700_003_600_000L,
            movements = listOf(
                WorkoutMovementItem(
                    name = "杠铃卧推",
                    restTimeSeconds = 90,
                    warmupRestTimeSeconds = 45,
                    sets = listOf(
                        WorkoutSetItem(
                            setIndex = 0,
                            weight = "20",
                            reps = "10",
                            isWarmup = true,
                            done = true,
                            actualRestSeconds = 48
                        )
                    )
                ),
                WorkoutMovementItem(
                    name = "推拉超级组",
                    isSuperSet = true,
                    restTimeSeconds = 90,
                    sets = listOf(
                        WorkoutSetItem(
                            setIndex = 0,
                            done = true,
                            superSetItems = listOf(
                                SuperSetSubItem(name = "杠铃卧推", weight = "40", reps = "10"),
                                SuperSetSubItem(name = "引体向上", reps = "8", selfWeight = true)
                            )
                        )
                    )
                )
            ),
            healthSummary = WorkoutHealthSummary(
                avgHeartRateBpm = 132,
                maxHeartRateBpm = 165,
                totalCaloriesKcal = 310
            ),
            clientRequestId = "req-123"
        )

        val payload = XunjiPayloadMapper.buildUpsertTrainRequest(session)
        assertEquals("train_open_api_v2", payload["schema_version"]!!.jsonPrimitive.content)
        assertEquals("req-123", payload["client_request_id"]!!.jsonPrimitive.content)

        val trainObj = payload["res"]!!.jsonArray[0].jsonObject
        assertEquals(999L, trainObj["localid"]!!.jsonPrimitive.content.toLong())
        assertNull(trainObj["heartRate"])
        assertNull(trainObj["note"])

        val movements = trainObj["movements"]!!.jsonArray
        val firstMove = movements[0].jsonObject
        assertNull(firstMove["key"])
        assertEquals("杠铃卧推", firstMove["name"]!!.jsonPrimitive.content)
        val firstSet = firstMove["sets"]!!.jsonArray[0].jsonObject
        assertEquals("热", firstSet["setType"]!!.jsonPrimitive.content)
        assertEquals(48, firstSet["restSeconds"]!!.jsonPrimitive.int)

        val supersetMove = movements[1].jsonObject
        val supersetItems = supersetMove["sets"]!!.jsonArray[0].jsonObject["items"]!!.jsonArray
        assertEquals(2, supersetItems.size)
        assertEquals("引体向上", supersetItems[1].jsonObject["name"]!!.jsonPrimitive.content)
        assertTrue(supersetItems[1].jsonObject["set"]!!.jsonObject["selfWeight"]!!.jsonPrimitive.boolean)
    }
}
