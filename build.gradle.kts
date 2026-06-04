plugins {
    id("java-library")
    id("io.freefair.lombok") version "9.4.0"
    id("io.papermc.paperweight.userdev") version "2.0.0-beta.21"
    id("com.gradleup.shadow") version "9.4.1"
}

group = "dev.faceless"
version = "1.0"

repositories {
    mavenCentral()
    maven ("https://jitpack.io")
}

dependencies {
    val localLibDir = "/home/faceless/Documents/Libraries/"

    //compileOnly("com.github.koca2000:NoteBlockAPI:1.6.2")
    paperweight.paperDevBundle("26.1.2.build.+")

    //implementation(files("$localLibDir/PackGenerator-1.0.jar"))
    implementation(files("$localLibDir/PluginUtils-1.0.jar"))
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks {
    build {
        dependsOn(shadowJar)
    }

    shadowJar {
        archiveClassifier.set("")

        val outputJarDir = "/home/faceless/IdeaProjects/BlueBlock/run/plugins"
        destinationDirectory.set(file(outputJarDir))
    }

    processResources {
        val props = mapOf("version" to version , "description" to project.description )
        filesMatching("paper-plugin.yml") {
            expand(props)
        }
    }
}
