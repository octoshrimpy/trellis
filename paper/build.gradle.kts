plugins { java }

java { toolchain { languageVersion = JavaLanguageVersion.of(25) } }

version = rootProject.version

dependencies {
    implementation(project(":core"))
    compileOnly("io.papermc.paper:paper-api:26.3.build.273-stable")
    compileOnly("com.github.SkriptLang:Skript:2.17.2") { isTransitive = false }

    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("io.papermc.paper:paper-api:26.3.build.273-stable")
    testImplementation("com.github.SkriptLang:Skript:2.17.2") { isTransitive = false }
    // a server made of plain objects, so the plugin can be tested without starting one
    testImplementation("org.mockbukkit.mockbukkit:mockbukkit-v26.3:4.134.1")
}

tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }

tasks.processResources {
    val v = project.version.toString()
    inputs.property("version", v)
    filesMatching("plugin.yml") { expand("version" to v) }
}

// the core goes into the plugin's jar; it has no dependencies of its own
tasks.jar {
    archiveBaseName = "Trellis"
    from(project(":core").sourceSets["main"].output)
    from(rootProject.file("LICENSE"))
}

tasks.test { useJUnitPlatform(); systemProperty("trellis.root", rootProject.projectDir.path) }
