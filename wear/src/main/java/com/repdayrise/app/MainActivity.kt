package com.repdayrise.app

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.material3.AppScaffold
import com.repdayrise.app.ui.DayriseWearTheme
import com.repdayrise.app.ui.TodayScreen
import com.repdayrise.app.wear.TodayStore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val flow = TodayStore.snapshot(applicationContext)
        setContent {
            val snapshot by flow.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()
            DayriseWearTheme {
                AppScaffold {
                    TodayScreen(snapshot) { habit ->
                        scope.launch {
                            if (!TodayStore.logHabit(applicationContext, habit.id)) phoneUnreachable()
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            TodayStore.pull(applicationContext)
            // After midnight (or on first run) the phone hasn't sent today yet, so ask for it.
            if (TodayStore.isStale(TodayStore.current(applicationContext))) TodayStore.requestRefresh(applicationContext)
        }
    }

    private fun phoneUnreachable() {
        Toast.makeText(this, "Can't reach your phone", Toast.LENGTH_SHORT).show()
    }
}
