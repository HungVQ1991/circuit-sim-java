subprojects {
    apply(plugin = "java")

    group = "circuitsim"
    version = "0.1.0"

    repositories { mavenCentral() }

    extensions.configure<JavaPluginExtension> {
        toolchain { languageVersion = JavaLanguageVersion.of(25) }
    }

    dependencies {
        "testImplementation"(platform("org.junit:junit-bom:5.14.5"))
        "testImplementation"("org.junit.jupiter:junit-jupiter")
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.compilerArgs.add("-Xlint:all,-serial,-this-escape")
    }
    tasks.withType<Test>().configureEach { useJUnitPlatform() }
}
