import java.lang.classfile.ClassFile
import java.lang.classfile.ClassTransform
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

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
    testImplementation(files(layout.buildDirectory.file("skript-for-tests.jar")).builtBy("skriptForTests"))
    // a server made of plain objects, so the plugin can be tested without starting one
    testImplementation("org.mockbukkit.mockbukkit:mockbukkit-v26.3:4.134.1")
    testCompileOnly("net.bytebuddy:byte-buddy:1.18.11")
}

tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }

tasks.processResources {
    val v = project.version.toString()
    inputs.property("version", v)
    filesMatching("paper-plugin.yml") { expand("version" to v) }
}

// the core goes into the plugin's jar; it has no dependencies of its own
tasks.jar {
    archiveBaseName = "Trellis"
    from(project(":core").sourceSets["main"].output)
    from(rootProject.file("LICENSE"))
}

// MockBukkit extends plugin classes, and Skript's is final. This copy, used by tests only, has that one flag cleared.
val skript by configurations.creating { isTransitive = false }
dependencies { skript("com.github.SkriptLang:Skript:2.17.2") }
tasks.register("skriptForTests") {
    val from = skript
    val to = layout.buildDirectory.file("skript-for-tests.jar")
    inputs.files(from)
    outputs.file(to)
    doLast {
        ZipFile(from.singleFile).use { z ->
            ZipOutputStream(to.get().asFile.outputStream().buffered()).use { out ->
                for (e in z.entries()) {
                    var b = z.getInputStream(e).readBytes()
                    if (e.name == "ch/njol/skript/Skript.class") {
                        val c = ClassFile.of()
                        val open = c.parse(b)
                        b = c.transformClass(open, ClassTransform.endHandler { x -> x.withFlags(open.flags().flagsMask() and 0x10.inv()) })
                    }
                    // MockBukkit can't make most of Skript's items; the tests need three
                    if (e.name.startsWith("aliases-english/") && e.name.endsWith(".sk"))
                        b = (if (e.name.endsWith("/food.sk")) "food:\n\tapple¦s = minecraft:apple\n\tstick¦s = minecraft:stick\n\tdiamond sword¦s = minecraft:diamond_sword\n" else "").toByteArray()
                    out.putNextEntry(ZipEntry(e.name))
                    out.write(b)
                    out.closeEntry()
                }
            }
        }
    }
}

tasks.test {
    useJUnitPlatform()
    enableAssertions = false // Skript asserts that a fresh world has time 0
    systemProperty("trellis.root", rootProject.projectDir.path)
    inputs.dir(rootProject.file("examples"))
    // MockBukkit skips a test when it lacks a method, which would hide that nothing was tested
    afterTest(KotlinClosure2<TestDescriptor, TestResult, Unit>({ t, r -> if (r.resultType == TestResult.ResultType.SKIPPED) throw GradleException("${t.name} was skipped") }))
}
