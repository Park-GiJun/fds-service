plugins {
    id("fds.kotlin")
    id("fds.testing")
    `java-library`
}

dependencies {
    implementation(libs.jackson.databind)
    implementation(libs.jackson.module.kotlin)
}
