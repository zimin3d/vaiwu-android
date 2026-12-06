package su.neit.vaiwu

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier

/**
 * Single-activity Compose host wiring [PetViewModel], [VoiceController], and
 * foreground/background lifecycle hooks for offline decay and autosave.
 */
class MainActivity : ComponentActivity() {
    private val viewModel: PetViewModel by viewModels()
    private lateinit var voice: VoiceController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        voice = VoiceController(
            activity = this,
            onText = viewModel::submitChat,
            onError = viewModel::reportError,
            remoteSynthesizer = viewModel::synthesizeChatSpeech,
        )
        setContent {
            VaiwuTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    VaiwuApp(viewModel, voice)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onForeground()
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            viewModel.onBackground()
        }
        super.onStop()
    }

    override fun onDestroy() {
        voice.close()
        super.onDestroy()
    }
}
