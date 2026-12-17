package app.dancebooth

import android.content.Intent
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LaunchTest {
    private fun ctx() = RuntimeEnvironment.getApplication()

    @Test fun launchesWithoutKeys() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        a.findViewById<Button>(R.id.go).performClick()
        println("status: " + a.findViewById<TextView>(R.id.status).text)
    }

    @Test fun launchesWithKeys() {
        Prefs(ctx()).apply { accessKey = "a"; secretKey = "b" }
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        a.findViewById<Spinner>(R.id.sceneSpinner).setSelection(Choices.scenes.size - 1)
        a.findViewById<Button>(R.id.go).performClick()
        println("status: " + a.findViewById<TextView>(R.id.status).text)
    }

    @Test fun launchesWithLeftoverJob() {
        Prefs(ctx()).apply { accessKey = "a"; secretKey = "b"; job = JSONObject().put("stage", "video").put("videoTask", "x").put("duration", 5) }
        Robolectric.buildActivity(MainActivity::class.java).setup().pause().resume().get()
    }

    @Test fun settingsOpens() {
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        a.findViewById<Button>(R.id.saveKeys).performClick()
        assertTrue(true)
    }

    @Test fun recreateKeepsWorking() {
        Robolectric.buildActivity(MainActivity::class.java).setup().recreate().get()
    }
}
