plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

dependencies {
    implementation(project(":core"))
    implementation(project(":commands:noop"))
    implementation(project(":commands:shutdown"))
    implementation(project(":commands:harbor"))
    implementation(project(":commands:codimango"))
    implementation(project(":commands:codimango_cloud"))
    implementation(project(":commands:control"))
    implementation(project(":commands:gradle"))
    implementation(project(":commands:just"))
}

application {
    mainClass.set("sollecitom.michel.app.MainKt")
    // Single configuration knob: where Michel runs. The wrapper script (../start.sh) sets this
    // from its positional arg (or defaults to <michel>/). Michel creates `.michel_state/` under
    // it on startup. Handler-specific context (harbor's `root`, gradle's `cwd`, etc.) goes in
    // each command's payload — not in global config.
    applicationDefaultJvmArgs = listOf(
        "-Dmichel.workdir=${project.findProperty("michel.workdir") ?: ""}",
    )
}
