package org.eyephone.app.touchscreen

import android.content.Context
import org.eyephone.core.tracker.NormalizedBox
import org.eyephone.core.tracker.PanelControl
import org.eyephone.core.tracker.RegisteredPanel
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local offline storage for registered appliance control panels.
 */
class PanelStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadPanels(): List<RegisteredPanel> {
        val raw = prefs.getString(KEY_PANELS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val result = ArrayList<RegisteredPanel>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val controlsArr = obj.getJSONArray("controls")
                val controls = ArrayList<PanelControl>(controlsArr.length())
                for (c in 0 until controlsArr.length()) {
                    val cObj = controlsArr.getJSONObject(c)
                    controls.add(
                        PanelControl(
                            id = cObj.getString("id"),
                            label = cObj.getString("label"),
                            box = NormalizedBox(
                                left = cObj.getDouble("left").toFloat(),
                                top = cObj.getDouble("top").toFloat(),
                                right = cObj.getDouble("right").toFloat(),
                                bottom = cObj.getDouble("bottom").toFloat(),
                            ),
                        ),
                    )
                }
                result.add(
                    RegisteredPanel(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        controls = controls,
                    ),
                )
            }
            result
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun savePanel(panel: RegisteredPanel): List<RegisteredPanel> {
        val updated = loadPanels().filterNot { it.id == panel.id } + panel
        persist(updated)
        return updated
    }

    fun deletePanel(panelId: String): List<RegisteredPanel> {
        val updated = loadPanels().filterNot { it.id == panelId }
        persist(updated)
        return updated
    }

    private fun persist(panels: List<RegisteredPanel>) {
        val arr = JSONArray()
        for (p in panels) {
            val controlsArr = JSONArray()
            for (c in p.controls) {
                controlsArr.put(
                    JSONObject()
                        .put("id", c.id)
                        .put("label", c.label)
                        .put("left", c.box.left.toDouble())
                        .put("top", c.box.top.toDouble())
                        .put("right", c.box.right.toDouble())
                        .put("bottom", c.box.bottom.toDouble()),
                )
            }
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("controls", controlsArr),
            )
        }
        prefs.edit().putString(KEY_PANELS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "eyephone_invisible_touchscreen"
        private const val KEY_PANELS = "registered_panels_v1"

        fun sampleMicrowavePanel(): RegisteredPanel = RegisteredPanel(
            id = "sample-microwave",
            name = "Sample Microwave",
            controls = listOf(
                PanelControl("temp", "Temperature", NormalizedBox(0.12f, 0.22f, 0.42f, 0.38f)),
                PanelControl("timer", "Timer", NormalizedBox(0.56f, 0.22f, 0.86f, 0.38f)),
                PanelControl("defrost", "Defrost", NormalizedBox(0.12f, 0.45f, 0.42f, 0.61f)),
                PanelControl("power", "Power", NormalizedBox(0.56f, 0.45f, 0.86f, 0.61f)),
                PanelControl("stop", "Stop", NormalizedBox(0.12f, 0.68f, 0.42f, 0.84f)),
                PanelControl("start", "Start", NormalizedBox(0.56f, 0.68f, 0.86f, 0.84f)),
            ),
        )
    }
}
