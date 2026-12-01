package com.vidflow.app.ui.player

import android.content.Context
import android.content.ContextWrapper
import android.view.Surface
import com.vidflow.app.data.preferences.DecoderPreference
import `is`.xyz.mpv.MPVLib
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class TestContext : ContextWrapper(null) {
    private val tempDir = File(System.getProperty("java.io.tmpdir"), "vidflow_test")
    init { tempDir.mkdirs() }
    override fun getApplicationContext(): Context = this
    override fun getFilesDir(): File = tempDir
    override fun getCacheDir(): File = tempDir
}

class FakeMpvNativeBridge : MpvNativeBridge {
    val options = mutableMapOf<String, String>()
    val properties = mutableMapOf<String, Any>()
    val executedCommands = mutableListOf<List<String>>()
    val observers = mutableListOf<MPVLib.EventObserver>()
    val observedProperties = mutableMapOf<String, Int>()

    var isCreated = false
    var isInitialized = false
    var isDestroyed = false

    override fun create(context: Context) { isCreated = true }
    override fun init() { isInitialized = true }
    override fun destroy() { isDestroyed = true }
    override fun attachSurface(surface: Surface) {}
    override fun detachSurface() {}
    override fun command(vararg cmd: String) { executedCommands.add(cmd.toList()) }
    override fun setOptionString(name: String, value: String): Int {
        options[name] = value
        return 0
    }
    override fun setPropertyString(name: String, value: String) { properties[name] = value }
    override fun getPropertyString(name: String): String? = properties[name] as? String
    override fun setPropertyInt(name: String, value: Int) { properties[name] = value }
    override fun getPropertyInt(name: String): Int? = properties[name] as? Int
    override fun setPropertyDouble(name: String, value: Double) { properties[name] = value }
    override fun getPropertyDouble(name: String): Double? = properties[name] as? Double
    override fun setPropertyBoolean(name: String, value: Boolean) { properties[name] = value }
    override fun getPropertyBoolean(name: String): Boolean? = properties[name] as? Boolean
    override fun addObserver(observer: MPVLib.EventObserver) { observers.add(observer) }
    override fun removeObserver(observer: MPVLib.EventObserver) { observers.remove(observer) }
    override fun observeProperty(property: String, format: Int) { observedProperties[property] = format }

    fun notifyProperty(property: String, value: String) {
        observers.toList().forEach { it.eventProperty(property, value) }
    }
    fun notifyProperty(property: String, value: Long) {
        observers.toList().forEach { it.eventProperty(property, value) }
    }
    fun notifyProperty(property: String, value: Double) {
        observers.toList().forEach { it.eventProperty(property, value) }
    }
    fun notifyProperty(property: String, value: Boolean) {
        observers.toList().forEach { it.eventProperty(property, value) }
    }
    fun notifyEvent(eventId: Int) {
        observers.toList().forEach { it.event(eventId) }
    }
}

class MpvPlayerControllerTest {

    private lateinit var bridge: FakeMpvNativeBridge
    private lateinit var controller: MpvPlayerController
    private lateinit var fakeContext: Context

    @Before
    fun setup() {
        bridge = FakeMpvNativeBridge()
        fakeContext = TestContext()
        controller = MpvPlayerController(fakeContext, bridge)
    }

    @Test
    fun `initialize configures documented defaults before init`() {
        controller.initialize(DecoderPreference.AUTO)

        assertTrue(bridge.isCreated)
        assertTrue(bridge.isInitialized)

        // Documented defaults per Spec §5, §9.3, §12.4
        assertEquals("gpu", bridge.options["vo"])
        assertEquals("android", bridge.options["gpu-context"])
        assertEquals("yes", bridge.options["opengl-es"])
        assertEquals("audio", bridge.options["video-sync"])
        assertEquals("vo", bridge.options["framedrop"])
        assertEquals("yes", bridge.options["keep-open"])
        assertEquals("all", bridge.options["hwdec-codecs"])
        assertEquals("mediacodec", bridge.options["hwdec"])
        assertEquals("HW (mediacodec)", controller.activeDecoderHardware.value)
    }

    @Test
    fun `initialize maps decoder preference to initial hwdec setting`() {
        val hwBridge = FakeMpvNativeBridge()
        MpvPlayerController(fakeContext, hwBridge).initialize(DecoderPreference.HW)
        assertEquals("mediacodec", hwBridge.options["hwdec"])

        val hwPlusBridge = FakeMpvNativeBridge()
        MpvPlayerController(fakeContext, hwPlusBridge).initialize(DecoderPreference.HW_PLUS)
        assertEquals("mediacodec-copy", hwPlusBridge.options["hwdec"])

        val swBridge = FakeMpvNativeBridge()
        MpvPlayerController(fakeContext, swBridge).initialize(DecoderPreference.SW)
        assertEquals("no", swBridge.options["hwdec"])
    }

    @Test
    fun `auto decoder fallback progresses HW to HW_PLUS to SW on errors`() {
        controller.initialize(DecoderPreference.AUTO)
        assertEquals("HW (mediacodec)", controller.activeDecoderHardware.value)

        // Stage 1 fallback: HW -> HW+
        controller.triggerAutoFallback("Test decode failure", reloadNeeded = false)
        assertEquals("mediacodec-copy", bridge.properties["hwdec"])
        assertEquals("HW+ (mediacodec-copy) [Auto]", controller.activeDecoderHardware.value)

        // Stage 2 fallback: HW+ -> SW
        controller.triggerAutoFallback("Test decode failure 2", reloadNeeded = false)
        assertEquals("no", bridge.properties["hwdec"])
        assertEquals("SW (software) [Auto Fallback]", controller.activeDecoderHardware.value)
    }

    @Test
    fun `explicit setDecoderMode resets auto fallback stage`() {
        controller.initialize(DecoderPreference.AUTO)
        controller.triggerAutoFallback("Initial fail")
        assertEquals("HW+ (mediacodec-copy) [Auto]", controller.activeDecoderHardware.value)

        controller.setDecoderMode(DecoderPreference.SW)
        assertEquals("no", bridge.properties["hwdec"])
        assertEquals("SW (software)", controller.activeDecoderHardware.value)

        controller.setDecoderMode(DecoderPreference.AUTO)
        assertEquals("mediacodec", bridge.properties["hwdec"])
        assertEquals("HW (mediacodec)", controller.activeDecoderHardware.value)
    }

    @Test
    fun `playback speed and hold-to-speed operate correctly`() {
        controller.initialize(DecoderPreference.AUTO)

        controller.setSpeed(1.5f)
        assertEquals(1.5f, controller.playbackSpeed.value)
        assertEquals(1.5, bridge.properties["speed"])

        // Start hold speed at 4x
        controller.startHoldSpeed(4.0f)
        assertTrue(controller.isHoldSpeedActive.value)
        assertEquals(4.0f, controller.activeHoldSpeed.value)
        assertEquals(4.0, bridge.properties["speed"])

        // Modulate hold speed to 8x
        controller.updateHoldSpeed(8.0f)
        assertEquals(8.0f, controller.activeHoldSpeed.value)
        assertEquals(8.0, bridge.properties["speed"])

        // Stop hold speed: restores original 1.5x speed
        controller.stopHoldSpeed()
        assertFalse(controller.isHoldSpeedActive.value)
        assertEquals(1.5f, controller.playbackSpeed.value)
        assertEquals(1.5, bridge.properties["speed"])
    }

    @Test
    fun `aspect ratio modes set correct panscan and aspect override`() {
        controller.initialize(DecoderPreference.AUTO)

        controller.setAspectRatio(AspectRatioMode.FIT)
        assertEquals(0.0, bridge.properties["panscan"])
        assertEquals("-1", bridge.properties["video-aspect-override"])

        controller.setAspectRatio(AspectRatioMode.ZOOM)
        assertEquals(1.0, bridge.properties["panscan"])
        assertEquals("-1", bridge.properties["video-aspect-override"])
    }

    @Test
    fun `cycleAspectRatio cycles FIT to FILL to ZOOM to FIT and updates mpv properties`() {
        controller.initialize(DecoderPreference.AUTO)
        assertEquals(AspectRatioMode.FIT, controller.aspectRatio.value)

        controller.cycleAspectRatio()
        assertEquals(AspectRatioMode.FILL, controller.aspectRatio.value)
        assertEquals(0.0, bridge.properties["panscan"])
        assertEquals("-1", bridge.properties["video-aspect-override"])

        controller.cycleAspectRatio()
        assertEquals(AspectRatioMode.ZOOM, controller.aspectRatio.value)
        assertEquals(1.0, bridge.properties["panscan"])
        assertEquals("-1", bridge.properties["video-aspect-override"])

        controller.cycleAspectRatio()
        assertEquals(AspectRatioMode.FIT, controller.aspectRatio.value)
        assertEquals(0.0, bridge.properties["panscan"])
        assertEquals("-1", bridge.properties["video-aspect-override"])
    }

    @Test
    fun `setSpeed and startHoldSpeed clamp speeds to supported range`() {
        controller.initialize(DecoderPreference.AUTO)
        assertEquals(8.0f, controller.maxSupportedSpeed)

        controller.setSpeed(0.1f)
        assertEquals(0.25f, controller.playbackSpeed.value)
        assertEquals(0.25, bridge.properties["speed"])

        controller.setSpeed(12.0f)
        assertEquals(8.0f, controller.playbackSpeed.value)
        assertEquals(8.0, bridge.properties["speed"])

        controller.startHoldSpeed(0.05f)
        assertTrue(controller.isHoldSpeedActive.value)
        assertEquals(0.25f, controller.activeHoldSpeed.value)
        assertEquals(0.25, bridge.properties["speed"])

        controller.updateHoldSpeed(16.0f)
        assertEquals(8.0f, controller.activeHoldSpeed.value)
        assertEquals(8.0, bridge.properties["speed"])

        controller.stopHoldSpeed()
        assertFalse(controller.isHoldSpeedActive.value)
        assertEquals(8.0f, controller.playbackSpeed.value)
        assertEquals(8.0, bridge.properties["speed"])
    }

    @Test
    fun `loop and mute toggle appropriate mpv properties`() {
        controller.initialize(DecoderPreference.AUTO)

        controller.setLoop(true)
        assertTrue(controller.isLooping.value)
        assertEquals("inf", bridge.properties["loop-file"])

        controller.setLoop(false)
        assertFalse(controller.isLooping.value)
        assertEquals("no", bridge.properties["loop-file"])

        controller.setMute(true)
        assertTrue(controller.isMuted.value)
        assertEquals("yes", bridge.properties["mute"])

        controller.setMute(false)
        assertFalse(controller.isMuted.value)
        assertEquals("no", bridge.properties["mute"])
    }

    @Test
    fun `track parsing populates audio and subtitle tracks`() {
        controller.initialize(DecoderPreference.AUTO)

        bridge.properties["track-list/count"] = 3
        bridge.properties["track-list/0/type"] = "audio"
        bridge.properties["track-list/0/id"] = 1
        bridge.properties["track-list/0/title"] = "English Audio"
        bridge.properties["track-list/0/lang"] = "eng"
        bridge.properties["track-list/0/selected"] = true

        bridge.properties["track-list/1/type"] = "audio"
        bridge.properties["track-list/1/id"] = 2
        bridge.properties["track-list/1/title"] = "Japanese Audio"
        bridge.properties["track-list/1/lang"] = "jpn"
        bridge.properties["track-list/1/selected"] = false

        bridge.properties["track-list/2/type"] = "sub"
        bridge.properties["track-list/2/id"] = 1
        bridge.properties["track-list/2/title"] = "English Subtitles"
        bridge.properties["track-list/2/lang"] = "eng"
        bridge.properties["track-list/2/selected"] = true

        controller.refreshTracks()

        assertEquals(2, controller.audioTracks.value.size)
        assertEquals("English Audio", controller.audioTracks.value[0].name)
        assertTrue(controller.audioTracks.value[0].isSelected)

        assertEquals(1, controller.subtitleTracks.value.size)
        assertEquals("English Subtitles", controller.subtitleTracks.value[0].name)
        assertTrue(controller.subtitleTracks.value[0].isSelected)

        // Select subtitle
        controller.setSubtitleTrack(1)
        assertEquals("1", bridge.properties["sid"])

        // Disable subtitle
        controller.setSubtitleTrack(null)
        assertEquals("no", bridge.properties["sid"])
    }

    @Test
    fun `load external subtitle issues mpv command`() {
        controller.initialize(DecoderPreference.AUTO)
        controller.loadExternalSubtitle("/data/subs/external.srt")

        val lastCmd = bridge.executedCommands.lastOrNull()
        assertEquals(listOf("sub-add", "/data/subs/external.srt", "select"), lastCmd)
    }

    @Test
    fun `release destroys mpv and clears resources`() {
        controller.initialize(DecoderPreference.AUTO)
        controller.release()

        assertTrue(bridge.isDestroyed)
        assertEquals(0, bridge.observers.size)

        // Second release and post-release calls remain safe no-ops
        controller.release()
        controller.play()
        controller.setSpeed(2.0f)
        assertEquals(1.0f, controller.playbackSpeed.value)
    }
}
