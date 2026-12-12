plugins { java; id("org.teavm") version "0.17.1" }
dependencies { implementation(project(":core")); implementation(teavm.libs.jso) }
tasks.withType<JavaCompile>().configureEach { options.release = 21; options.encoding = "UTF-8" }
teavm.js { mainClass = "dev.trellis.studio.Bridge"; targetFileName = "trellis-core.js"; moduleType = org.teavm.gradle.api.JSModuleType.ES2015 }
