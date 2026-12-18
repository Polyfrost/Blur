plugins {
	java
	id("net.fabricmc.fabric-loom-remap") version "1.20.+"
	id("ploceus") version "1.20.+"
	id("me.modmuss50.mod-publish-plugin") version "2.2.1"
}

group = "eu.midnightdust.blur"
version = "6.3.7+mc1.8.9-fabric"
base.archivesName = "LegacyGuiBlur"

val oneConfigVersion = "1.11.3"
val modTogglesVersion = "1.0.0"

repositories {
	mavenLocal()
	maven("https://moehreag.duckdns.org/maven/releases")
	maven("https://repo.polyfrost.org/releases")
	maven("https://packages.jetbrains.team/maven/p/cmp/dev") {
		content { includeGroup("org.jetbrains.skiko") }
	}
	maven("https://maven.cloverclient.com/releases") {
		content { includeGroup("pl.tomgirl") }
	}
	mavenCentral()
	google()
}

ploceus {
	setIntermediaryGeneration(2)
}

loom {
	mods {
		create("blur") {
			sourceSet("main")
		}
	}
	runs {
		remove(getByName("server"))
	}
}

dependencies {
	minecraft("com.mojang:minecraft:1.8.9")
	mappings(ploceus.featherMappings("1"))

	modImplementation("net.fabricmc:fabric-loader:0.19.3")
	ploceus.dependOsl("0.20.3")
	modImplementation("com.terraformersmc:modmenu:0.5.0+mc1.8.9")
	modImplementation("org.polyfrost.oneconfig:1.8.9-ornithe:$oneConfigVersion")
	for (module in arrayOf("config", "config-impl", "events", "internal", "ui", "utils", "hud")) {
		implementation("org.polyfrost.oneconfig:$module:$oneConfigVersion")
	}
	implementation("org.polyfrost.oneconfig:mod-toggles:$modTogglesVersion")
}

tasks.processResources {
	inputs.property("version", version)
	filesMatching("fabric.mod.json") {
		expand("version" to version)
	}
}

tasks.withType<JavaCompile>().configureEach {
	options.encoding = "UTF-8"
	options.release = 25
}

java {
	sourceCompatibility = JavaVersion.VERSION_25
	targetCompatibility = JavaVersion.VERSION_25
	withSourcesJar()
}

val modVersion = version.toString().substringBefore('+')
val modrinthToken = listOf("oneconfig.publish.modrinth.token", "publish.modrinth.token", "modrinth.token")
	.firstNotNullOfOrNull { findProperty(it) }?.toString()?.takeIf { it.isNotBlank() }

fun currentChangelogSection(): String? {
	val file = rootProject.file("CHANGELOG.md")
	if (!file.exists()) return null
	val lines = file.readLines()
	val start = lines.indexOfFirst { it.startsWith("## ") && it.trimEnd().endsWith(" v$modVersion") }
	if (start < 0) return null
	val end = (start + 1 until lines.size).firstOrNull { lines[it].startsWith("#") } ?: lines.size
	return lines.subList(start + 1, end).joinToString("\n").trim().takeIf { it.isNotEmpty() }
}

val validateChangelog = tasks.register("validateChangelog") {
	doLast {
		if (currentChangelogSection() == null) throw GradleException("CHANGELOG.md has no section for v$modVersion.")
	}
}

tasks.publishMods.configure {
	dependsOn(validateChangelog)
}

publishMods {
	file = tasks.remapJar.flatMap { it.archiveFile }
	displayName = "Legacy GUI Blur ${project.version}"
	version = project.version.toString()
	changelog = providers.provider { currentChangelogSection() ?: throw GradleException("CHANGELOG.md has no section for v$modVersion.") }
	type = STABLE
	modLoaders.add("ornithe")
	dryRun = modrinthToken == null

	modrinth {
		projectId = "DAQQfcTq"
		accessToken = modrinthToken.orEmpty()
		minecraftVersions.add("1.8.9")
		requires("oneconfig")
	}
}
