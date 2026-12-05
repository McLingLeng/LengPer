plugins {
    `java-library`
}

group = "org.lengper.example"
version = "1.0.0"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    // When built inside the LengPer repository, point directly to the compiled lengper-mio-api jar or publishToMavenLocal
    compileOnly(files("../../lengper-mio-api/build/libs/lengper-mio-api-26.2.local-SNAPSHOT.jar"))
    compileOnly("org.ow2.asm:asm:9.10.1")
    compileOnly("org.slf4j:slf4j-api:2.0.18")
}

tasks.jar {
    archiveBaseName.set("arcanetech")
    archiveExtension.set("mio.jar")
}
