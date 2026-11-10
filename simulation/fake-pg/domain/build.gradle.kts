plugins {
    id("fds.domain")
    `java-test-fixtures`
}

dependencies {
    implementation(project(":libs:kernel"))
    implementation(project(":libs:contracts"))
    testFixturesImplementation(project(":libs:contracts"))
    testImplementation(project(":libs:contracts"))
}
