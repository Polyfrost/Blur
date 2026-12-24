plugins {
    id("org.polyfrost.mod")
}

polyfrost {
    oneconfig("config", "config-impl", "ui", "utils")
}

dependencies {
    modImplementation("com.terraformersmc:modmenu:${polyfrost.prop("deps.modmenu")}")
}
