plugins {
    `java-library`
}

description = "LengPer 26.2 Pre-Main JVM Bytecode Injection Agent (AccessWidener + Self-Developed @MioMixin Weaver)"

dependencies {
    api(project(":lengper-mio-api"))
    implementation("org.ow2.asm:asm:9.10.1")
    implementation("org.ow2.asm:asm-commons:9.10.1")
    implementation("org.ow2.asm:asm-tree:9.10.1")
    implementation("com.google.code.gson:gson:2.14.0")
}

val agentManifestAttributes = mapOf(
    "Premain-Class" to "org.lengper.agent.LengPerAgent",
    "Agent-Class" to "org.lengper.agent.LengPerAgent",
    "Can-Redefine-Classes" to "true",
    "Can-Retransform-Classes" to "true",
    "Implementation-Title" to "LengPer-Agent",
    "Implementation-Version" to project.version
)

tasks.jar {
    archiveBaseName.set("lengper-agent")
    manifest {
        attributes(agentManifestAttributes)
    }
}

/**
 * 构建自包含的 standalone `-javaagent:lengper-agent-all.jar` 产物（内置 ASM 9.10.1、Gson 与 Mio API，开箱即用）。
 */
tasks.register<Jar>("fatAgentJar") {
    group = "build"
    description = "Builds a self-contained standalone LengPer Pre-Main JVM Agent JAR"
    archiveBaseName.set("lengper-agent")
    archiveClassifier.set("all")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes(agentManifestAttributes)
    }
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({
        configurations.runtimeClasspath.get()
            .filter { it.name.endsWith(".jar") }
            .map { zipTree(it) }
    }) {
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/MANIFEST.MF", "module-info.class")
    }
}
