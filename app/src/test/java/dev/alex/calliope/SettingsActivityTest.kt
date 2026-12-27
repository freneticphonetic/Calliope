package dev.alex.calliope

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-port-xhdpi")
class SettingsActivityTest {
    private fun all(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
    private fun views(a: SettingsActivity)=all(a.findViewById(android.R.id.content))
    private fun button(a: SettingsActivity, text: String)=views(a).filterIsInstance<Button>().first { it.text.toString().startsWith(text) }
    @Test fun everydayControlsVisibleAndDetailsCollapsed() {
        val c=Robolectric.buildActivity(SettingsActivity::class.java).setup()
        try {
            val a=c.get()
            assertTrue(button(a,"Save & listen").isShown)
            assertTrue(button(a,"Stop").isShown)
            assertTrue(button(a,"Save settings").isShown)
            assertEquals(2,views(a).filterIsInstance<SeekBar>().count { it.isShown })
            assertFalse(button(a,"Export diagnostics").isShown)
            button(a,"Fine tuning").performClick()
            assertEquals(5,views(a).filterIsInstance<SeekBar>().count { it.isShown })
            button(a,"Performance & diagnostics").performClick()
            assertTrue(button(a,"Export diagnostics").isShown)
        } finally { c.pause().stop().destroy() }
    }
    @Test fun unsavedPronunciationSurvivesRecreationAndCanBeSaved() {
        val c=Robolectric.buildActivity(SettingsActivity::class.java).setup()
        try {
            var a=c.get();button(a,"Pronunciation").performClick()
            views(a).filterIsInstance<EditText>().first { it.isShown }.setText("Calliope=kuh LYE uh pee")
            c.recreate();a=c.get()
            assertEquals("Calliope=kuh LYE uh pee",views(a).filterIsInstance<EditText>().first { it.isShown }.text.toString())
            button(a,"Save settings").performClick()
            assertEquals("Calliope=kuh LYE uh pee",Profiles(a).current().dictionary)
        } finally { c.pause().stop().destroy() }
    }
    @Test fun renderPhoneLayout() {
        val c=Robolectric.buildActivity(SettingsActivity::class.java).setup()
        try {
            val a=c.get(); val root=a.findViewById<View>(android.R.id.content)
            root.measure(View.MeasureSpec.makeMeasureSpec(786,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1550,View.MeasureSpec.EXACTLY))
            root.layout(0,0,786,1550)
            val bitmap=android.graphics.Bitmap.createBitmap(786,1550,android.graphics.Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bitmap))
            val file=java.io.File("build/reports/local-voice-settings.png");file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
            assertTrue(button(a,"Save & listen").bottom <= root.height)
        } finally { c.pause().stop().destroy() }
    }

    @Test fun filteredVoiceSelectionSavesTheIntendedSpeaker() {
        val c=Robolectric.buildActivity(SettingsActivity::class.java).setup()
        try {
            val a=c.get()
            views(a).filterIsInstance<Button>().first { it.text.contains("Choose voice") }.performClick()
            val dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
            val controls=all(dialog.window!!.decorView)
            controls.filterIsInstance<EditText>().single().setText("Lewis")
            val list=controls.filterIsInstance<android.widget.ListView>().single()
            assertEquals(1,list.adapter.count)
            list.performItemClick(list.adapter.getView(0,null,list),0,0)
            button(a,"Save settings").performClick()
            assertEquals(27,Profiles(a).current().speaker)
        } finally { c.pause().stop().destroy() }
    }

}
