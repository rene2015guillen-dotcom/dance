package app.dancebooth

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast

class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        val prefs = Prefs(this)
        val access = findViewById<EditText>(R.id.accessKey)
        val secret = findViewById<EditText>(R.id.secretKey)
        val base = findViewById<EditText>(R.id.baseUrl)
        val model = findViewById<EditText>(R.id.model)
        val imageModel = findViewById<EditText>(R.id.imageModel)
        access.setText(prefs.accessKey)
        secret.setText(prefs.secretKey)
        base.setText(prefs.baseUrl)
        model.setText(prefs.videoModel)
        imageModel.setText(prefs.imageModel)
        findViewById<Button>(R.id.saveKeys).setOnClickListener {
            prefs.accessKey = access.text.toString()
            prefs.secretKey = secret.text.toString()
            prefs.baseUrl = base.text.toString()
            prefs.videoModel = model.text.toString()
            prefs.imageModel = imageModel.text.toString()
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
