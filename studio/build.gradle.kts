plugins { java; id("org.teavm") version "0.17.1" }

dependencies {
    implementation(project(":core"))
    implementation(teavm.libs.jso)
}

tasks.withType<JavaCompile>().configureEach { options.release = 21; options.encoding = "UTF-8" }

teavm.js {
    mainClass = "dev.trellis.studio.Bridge"
    targetFileName = "trellis-core.js"
    moduleType = org.teavm.gradle.api.JSModuleType.ES2015
}

// gradle :studio:page: the whole studio as studio/build/trellis-studio.html
val page by tasks.registering(JavaExec::class) {
    val js = layout.buildDirectory.file("generated/teavm/js/trellis-core.js")
    val out = layout.buildDirectory.file("trellis-studio.html")
    dependsOn(tasks.generateJavaScript)
    inputs.files(js, "src/web", rootProject.file("examples"))
    outputs.file(out)
    classpath = project(":core").sourceSets["tools"].runtimeClasspath
    mainClass = "dev.trellis.tools.StudioPage"
    args(rootProject.projectDir, js.get().asFile, out.get().asFile)
}
tasks.assemble { dependsOn(page) }

// The server's JVM and the compiled JavaScript have to give the same answers, byte for byte.
// gradle :studio:parity (needs Node.js)
val answers by tasks.registering(JavaExec::class) {
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "dev.trellis.studio.Answers"
    args(rootProject.projectDir, layout.buildDirectory.file("answers.txt").get().asFile)
}
tasks.register<Exec>("parity") {
    dependsOn(answers, tasks.generateJavaScript)
    commandLine("node", rootProject.file("tools/parity.mjs"))
}
// the folder has no JUnit tests; its check is the comparison above
tasks.test { enabled = false }
tasks.check { dependsOn("parity") }
