package ru.nnk.tabletcatalog

import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableLongStateOf
import ru.nnk.tabletcatalog.content.ContentSource
import ru.nnk.tabletcatalog.kiosk.KioskController
import ru.nnk.tabletcatalog.ui.CatalogApp

class MainActivity : ComponentActivity() {

    private lateinit var kiosk: KioskController

    /** Uptime of the last touch anywhere in the window: the kiosk's idle timer reads it. */
    private val lastTouch = mutableLongStateOf(SystemClock.uptimeMillis())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        kiosk = KioskController(this)
        val source = ContentSource(applicationContext)
        setContent { CatalogApp(source, kiosk, lastTouch) }
    }

    override fun onResume() {
        super.onResume()
        lastTouch.longValue = SystemClock.uptimeMillis()
        kiosk.onResume()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        lastTouch.longValue = SystemClock.uptimeMillis()
        return super.dispatchTouchEvent(ev)
    }
}
