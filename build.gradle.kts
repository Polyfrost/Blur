plugins {
    id("org.polyfrost.mod")
    kotlin("jvm")
}

polyfrost {
    oneconfig("config", "config-impl", "ui", "utils")
}

dependencies {
    modImplementation("com.terraformersmc:modmenu:${polyfrost.prop("deps.modmenu")}")
}
