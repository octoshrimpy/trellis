plugins { java }

java { toolchain { languageVersion = JavaLanguageVersion.of(25) } }

dependencies {
    implementation(project(":core"))
    compileOnly("io.papermc.paper:paper-api:26.3.build.273-stable")
    compileOnly("com.github.SkriptLang:Skript:2.17.2") { isTransitive = false }
}

tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }

tasks.register("cp") { val c = configurations.compileClasspath; doLast { println(c.get().asPath) } }
