package com.fmswitch.fm1kit

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterRefusalTest {
    private fun fm1V15(): FwscPackage {
        val bytes = javaClass.classLoader!!.getResourceAsStream("FM-1_015.fwsc")!!.readBytes()
        return FwscPackage.read(bytes)
    }

    private fun smkSloop(): FwscPackage {
        val bytes = javaClass.classLoader!!.getResourceAsStream("sloop-pro-2.8.4.fwsc")!!.readBytes()
        return FwscPackage.read(bytes)
    }

    private fun device(options: SimulatedOptions = SimulatedOptions()): SimulatedFM1 =
        SimulatedFM1(options.copy(requestIntervalMs = 0, rebootDurationMs = 40))

    @Test
    fun installRefusesFm1PackageOnSmkHardware() = runBlocking {
        val fm1 = device(SimulatedOptions(installedIdentity = FM1Identity.parse("SMK-37 Pro_900")!!))
        val updater = FM1Updater(fm1, UpdaterTiming.Fast)
        fm1.prepare(fm1V15())
        try {
            updater.install(fm1V15(), InstallOptions(confirmsSwitchingFirmware = true))
            throw AssertionError("expected WrongPackageBoard")
        } catch (error: FM1UpdateError.WrongPackageBoard) {
            assertTrue(error.message!!.contains("FM-1"))
        }
        fm1.shutdown()
    }

    @Test
    fun installRefusesSmkPackageOnFm1Hardware() = runBlocking {
        val fm1 = device()
        val package_ = smkSloop()
        fm1.prepare(package_)
        val updater = FM1Updater(fm1, UpdaterTiming.Fast)
        try {
            updater.install(package_, InstallOptions(confirmsSwitchingFirmware = true, allowSiblingSmkModels = true))
            throw AssertionError("expected WrongPackageBoard")
        } catch (error: FM1UpdateError.WrongPackageBoard) {
            assertTrue(error.message!!.contains("SMK-37"))
        }
        fm1.shutdown()
    }

    @Test
    fun installRefusesChanceTheMakerSmkFirmware() = runBlocking {
        val identity = FM1Identity.parse("SMK-37_931")!!
        val fm1 = device(SimulatedOptions(installedIdentity = identity))
        fm1.prepare(fm1V15())
        val updater = FM1Updater(fm1, UpdaterTiming.Fast)
        try {
            updater.install(fm1V15(), InstallOptions(confirmsSwitchingFirmware = true))
            throw AssertionError("expected OtherSmkFirmware")
        } catch (_: FM1UpdateError.OtherSmkFirmware) {
        }
        fm1.shutdown()
    }

    @Test
    fun checkRefusesSmkPackageWhenOpenFm1CapabilityWouldHaveBypassedModels() = runBlocking {
        val fm1 = device(SimulatedOptions(installedIdentity = FM1Identity.parse("FM-1_8000014")!!))
        val updater = FM1Updater(fm1, UpdaterTiming.Fast)
        try {
            updater.check(smkSloop())
            throw AssertionError("expected refusal")
        } catch (error: FM1UpdateError) {
            assertTrue(error is FM1UpdateError.WrongPackageBoard || error is FM1UpdateError.ModelMismatch)
        }
        fm1.shutdown()
    }

    @Test
    fun installRefusesSmkProPackageOnSmkElite() = runBlocking {
        val fm1 = device(SimulatedOptions(installedIdentity = FM1Identity.parse("SMK-37 Elite_900")!!))
        val package_ = smkSloop()
        fm1.prepare(package_)
        val updater = FM1Updater(fm1, UpdaterTiming.Fast)
        try {
            updater.install(package_, InstallOptions(confirmsSwitchingFirmware = true))
            throw AssertionError("expected ModelMismatch")
        } catch (_: FM1UpdateError.ModelMismatch) {
        }
        fm1.shutdown()
    }

    @Test
    fun resumeRefusesForeignLoader() = runBlocking {
        val foreign = FM1Identity.parse("ota-SMK-37_500")!!
        val transport = FixedIdentityTransport(foreign)
        val updater = FM1Updater(transport, UpdaterTiming.Fast)
        try {
            updater.resume(smkSloop())
            throw AssertionError("expected ForeignLoader")
        } catch (_: FM1UpdateError.ForeignLoader) {
        }
    }

    @Test
    fun resumeRefusesFm1PackageWhenLoaderReportsSmkModel() = runBlocking {
        val smkLoader = FM1Identity.parse("ota-SMK-37 Pro_009")!!
        val updater = FM1Updater(FixedIdentityTransport(smkLoader), UpdaterTiming.Fast)
        try {
            updater.resume(fm1V15())
            throw AssertionError("expected WrongPackageBoard")
        } catch (error: FM1UpdateError.WrongPackageBoard) {
            assertTrue(error.message!!.contains("FM-1"))
        }
    }

    private class FixedIdentityTransport(private val identity: FM1Identity) : MidiTransport {
        private val port = MidiPortDescriptor("fixed", "FM-1")

        override suspend fun ports(): List<MidiPortDescriptor> = listOf(port)

        override suspend fun open(opened: MidiPortDescriptor): MidiConnection = object : MidiConnection {
            override val port: MidiPortDescriptor = opened
            override val isLost = false
            private var pendingHandshake = false

            override fun send(sysex: ByteArray) {
                if (sysex.contentEquals(FM1Message.HANDSHAKE_QUERY)) pendingHandshake = true
            }

            override suspend fun receive(timeoutMs: Long): ByteArray? {
                if (pendingHandshake) {
                    pendingHandshake = false
                    return identity.handshakeReply()
                }
                return null
            }

            override fun drain() = Unit

            override fun close() = Unit
        }

        override fun changes(onChange: () -> Unit) = AutoCloseable { }
    }
}