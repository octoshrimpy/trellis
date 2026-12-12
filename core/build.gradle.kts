plugins { `java-library` }

// Plain Java with no dependencies: the server runs it, and TeaVM compiles the same classes
// for the studio, so both lay out dialogs with one implementation.
tasks.withType<JavaCompile>().configureEach { options.release = 21; options.encoding = "UTF-8" }

// Developer tools that aren't part of the library.
val tools by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

// gradle :core:vanillaIcons -Pclient=<client.jar>: refreshes the icon table for a new Minecraft version
tasks.register<JavaExec>("vanillaIcons") {
    classpath = tools.runtimeClasspath
    mainClass = "dev.trellis.tools.VanillaIcons"
    args(providers.gradleProperty("client").getOrElse(""), file("src/main/resources/vanilla-icons.txt"))
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    inputs.dir(rootProject.file("examples"))
    systemProperty("trellis.root", rootProject.projectDir.path)
    systemProperty("trellis.update", providers.gradleProperty("updateFixtures").isPresent.toString())
}

// gradle :core:reference: refreshes schema/layout.schema.json and docs/components.md
tasks.register<JavaExec>("reference") {
    classpath = tools.runtimeClasspath
    mainClass = "dev.trellis.tools.Reference"
    args(rootProject.projectDir)
}
