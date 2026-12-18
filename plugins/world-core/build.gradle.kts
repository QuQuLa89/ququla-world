// プラグイン固有の依存関係やタスクを追加する場合はここに記述します。
dependencies {
    implementation(rootProject.libs.sqlite.jdbc) {
        exclude(group = "org.slf4j")
    }
}
