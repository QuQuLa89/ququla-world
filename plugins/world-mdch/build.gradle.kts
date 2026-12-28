dependencies {
    compileOnly(project(":plugins:world-core"))
    compileOnly(rootProject.libs.sqlite.jdbc)
    testImplementation(project(":plugins:world-core"))
    testImplementation(rootProject.libs.sqlite.jdbc) {
        exclude(group = "org.slf4j")
    }
}
