package com.utako.app.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.collect.ImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UsbAudioOutputTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun device(type: Int): AudioDeviceInfo = AudioDeviceInfoBuilder.newBuilder().setType(type).build().also {
        // The shadow builder omits capability arrays that Android's AudioPort always supplies.
        val port = org.robolectric.util.ReflectionHelpers.getField<Any>(it, "mPort")
        // Android supplies a non-null name; API 24 getProductName() calls length() on it.
        org.robolectric.util.ReflectionHelpers.setField(port, "mName", "Test USB DAC")
        for (field in listOf("mSamplingRates", "mFormats", "mChannelMasks", "mChannelIndexMasks")) {
            org.robolectric.util.ReflectionHelpers.setField(port, field, intArrayOf())
        }
    }

    @Test fun mediaRouteWinsOverConnectedBluetooth() {
        val audio = context.getSystemService(AudioManager::class.java)
        val usb = device(AudioDeviceInfo.TYPE_USB_DEVICE)
        val bluetooth = device(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        shadowOf(audio).setOutputDevices(listOf(bluetooth, usb))
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        shadowOf(audio).setAudioDevicesForAttributes(attributes, ImmutableList.of(usb))
        assertEquals(OutputKind.Usb, outputInfo(context).kind)
    }

    @Test fun unknownMediaRouteFallsBackToConnectedUsb() {
        val audio = context.getSystemService(AudioManager::class.java)
        shadowOf(audio).setOutputDevices(listOf(device(AudioDeviceInfo.TYPE_USB_HEADSET)))
        assertEquals(OutputKind.Usb, outputInfo(context).kind)
    }

    @Test fun speakerMediaRouteDoesNotClaimConnectedDacIsPlaying() {
        val audio = context.getSystemService(AudioManager::class.java)
        shadowOf(audio).setOutputDevices(listOf(device(AudioDeviceInfo.TYPE_USB_DEVICE)))
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        shadowOf(audio).setAudioDevicesForAttributes(attributes, ImmutableList.of(device(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)))
        assertEquals(OutputKind.Phone, outputInfo(context).kind)
    }

    @Test fun directUsbOverridesThePhoneRouteUntilRelease() {
        val app = (context as com.utako.app.MusicApp).container
        val main = shadowOf(android.os.Looper.getMainLooper())
        val speaker = com.utako.app.data.Settings.SPEAKER
        app.settings.setPerDevice(true, speaker)
        app.playbackOutput.status.value = OutputStatus(OutputMode.Usb, "48000 Hz", "Test USB DAC")
        main.idle()
        assertEquals("Test USB DAC", app.currentOutput.value.name)
        assertEquals(com.utako.app.data.Settings.HEADPHONES, app.settings.soundSet.value)
        app.playbackOutput.status.value = null
        main.idle()
        assertEquals(OutputKind.Phone, app.currentOutput.value.kind)
        assertEquals(speaker, app.settings.soundSet.value)
    }

    @Test @Config(sdk = [24]) fun detectsUsbAccessoryAndRemovalThroughAndroidCallbacks() {
        val audio = context.getSystemService(AudioManager::class.java)
        var kind = OutputKind.Phone
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) { kind = outputInfo(context).kind }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { kind = outputInfo(context).kind }
        }
        audio.registerAudioDeviceCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))
        try {
            val usb = device(AudioDeviceInfo.TYPE_USB_ACCESSORY)
            shadowOf(audio).addOutputDevice(usb, true)
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(OutputKind.Usb, kind)
            shadowOf(audio).removeOutputDevice(usb, true)
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(OutputKind.Phone, kind)
        } finally { audio.unregisterAudioDeviceCallback(callback) }
    }

    @Test fun recognizesEveryAndroidUsbAudioOutput() {
        listOf(AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY)
            .forEach { assertTrue("USB type $it", isUsbAudioOutput(it)) }
    }

    @Test fun otherOutputsAreNotUsbDacs() {
        listOf(AudioDeviceInfo.TYPE_UNKNOWN, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            .forEach { assertFalse("non-USB type $it", isUsbAudioOutput(it)) }
    }
}
