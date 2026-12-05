plugins {
    alias(deps.plugins.kotlin.jvm)
}

dependencies {
    api(deps.detekt.api)
}

// The module is a detekt plugin itself, so it can't apply the `configuration` convention plugin that wires JUnit 5
tasks.withType<Test> {
    useJUnitPlatform()
}