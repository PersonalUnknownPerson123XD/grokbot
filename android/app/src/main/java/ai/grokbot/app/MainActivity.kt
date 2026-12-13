package ai.grokbot.app

import ai.grokbot.app.data.CoreRepository
import ai.grokbot.app.ui.AppViewModel
import ai.grokbot.app.ui.GrokBotApp
import ai.grokbot.app.ui.theme.GrokBotTheme
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import uniffi.grokbot_core.Core

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: AppViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val core = Core(applicationContext.filesDir.absolutePath)
        val repo = CoreRepository(core)

        viewModel = ViewModelProvider(
            this,
            AppViewModel.factory(repo),
        )[AppViewModel::class.java]

        setContent {
            GrokBotTheme {
                GrokBotApp(viewModel)
            }
        }
    }
}