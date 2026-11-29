package fr.tramtrain.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import fr.tramtrain.app.ui.TramTrainApp
import fr.tramtrain.app.ui.TramTrainTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TramTrainTheme { TramTrainApp() }
        }
    }
}
