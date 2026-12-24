package eu.midnightdust.blur

import net.ornithemc.osl.entrypoints.api.client.ClientModInitializer
import org.apache.logging.log4j.LogManager
import org.apache.logging.log4j.Logger

object Blur : ClientModInitializer {
    const val MOD_ID = "blur"

    @JvmField
    val LOGGER: Logger = LogManager.getLogger(MOD_ID)

    override fun initClient() {
        BlurConfig.preload()
    }
}
