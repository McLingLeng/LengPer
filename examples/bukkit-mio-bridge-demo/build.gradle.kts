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
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    // LengPer 26.2 API (leaf-api includes Paper 26.2 API + lengper-mio-api)
    compileOnly(files("../../leaf-api/build/libs/leaf-api-26.2.local-SNAPSHOT.jar"))
    compileOnly(files("../../lengper-mio-api/build/libs/lengper-mio-api-26.2.local-SNAPSHOT.jar"))
    compileOnly(files("../mio-example-arcanetech/build/libs/arcanetech-1.0.0.mio.jar"))
}
