# ququla-world

自作 Minecraft（Purpur `26.3` / Java `25`）プラグインのモノレポと、自宅 Linux サーバー向け自動デプロイ基盤です。
GitHub Actions のクラウド環境で全プラグインの検証とビルドを行い、ビルド済み `.jar` のみを Self-hosted Runner 経由で Docker コンテナへ反映・再起動します。
新しいプラグインを追加する場合は、`plugins/<name>/` 配下に `build.gradle.kts` とソースを置くだけで自動ビルドとデプロイ対象に含まれます。

---

## 1. システム構成とデプロイフロー

重いコンパイルと単体テストは GitHub クラウドで完結させ、ホストサーバー側は成果物の差し替えと Docker Compose の再起動だけを担当します。

```mermaid
flowchart LR
    Dev["開発端末 (Kotlin / Gradle)"] -->|"PR / main push"| GH["GitHub Repository (ququla-world)"]
    GH -->|"CI / CD build (ubuntu-latest)"| Build["ktlint + JUnit5 + shadowJar"]
    Build -->|"Actions Artifact (*.jar)"| Runner["Self-hosted Runner (Linux / Docker)"]
    Runner -->|"plugins/*.jar 全入替 + compose up -d"| MC["Purpur 26.3 コンテナ (Java 25)"]
```

| 構成要素 | 採用技術 | 役割 |
| :--- | :--- | :--- |
| **ビルド基盤** | Gradle `9.9.4` + Version Catalog | `plugins/` 配下の全サブプロジェクトを統一設定で一括ビルドします |
| **言語・API** | Kotlin `2.4.21` / Paper API `26.3` | Purpur 上位互換の `paper-api` を使い、サーバー互換性を保ちます |
| **サーバー本体** | Docker (`itzg/minecraft-server:java25` / `PURPUR`) | コンテナ起動時に `plugins/*.jar` のみを更新し、ワールドと設定を残します |
| **デプロイ基盤** | GitHub Actions (`ci.yml` / `cd.yml`) | クラウドビルドと Self-hosted Runner への自動反映を担います |

---

## 2. ディレクトリ構成

`plugins/` 配下を `settings.gradle.kts` が自動走査するため、ルート設定を書き換えずにプラグインを増やせます。

```text
ququla-world/
├── .github/workflows/
│   ├── ci.yml                 # PR・push時のクラウド検証 (ubuntu-latest固定)
│   └── cd.yml                 # main反映・手動実行時のビルドと配備 (self-hosted)
├── gradle/
│   └── libs.versions.toml     # Kotlin / Paper API / Shadow / ktlint のバージョン管理
├── plugins/
│   └── world-core/            # 基盤プラグイン (サンプル兼コア機能)
├── server/
│   ├── compose.yaml           # Purpur 26.3 サーバー定義 (port 25565)
│   └── scripts/
│       └── deploy-and-restart.sh  # 競合停止・JAR入替・コンテナ再起動スクリプト
├── build.gradle.kts           # プラグイン共通ビルド設定 (Java 25 / ShadowJar / ktlint)
└── settings.gradle.kts        # plugins/* 自動認識設定
```

---

## 3. 新規プラグインの追加手順

1. `plugins/<kebab-case-name>/` ディレクトリを作成し、空の `build.gradle.kts`（または固有依存のみ）を配置します。
2. `src/main/resources/paper-plugin.yml` と `src/main/kotlin/...` にプラグイン本体を実装します。
3. `./gradlew check shadowJar` でフォーマット・テスト・`.jar` 生成を確認し、`main` へマージします。

---

## 4. Public 運用におけるセキュリティ設計

Self-hosted Runner を自宅サーバーに接続したままリポジトリを Public 公開するため、外部 PR による任意コード実行を防ぐ境界を設けています。

| 境界・対策 | 設定内容 | 目的 |
| :--- | :--- | :--- |
| **Runner の分離** | `ci.yml` は `ubuntu-latest` 固定、`cd.yml` の `deploy` のみ `self-hosted` | Fork PR の検証コードを自宅サーバーで絶対に実行させないため |
| **実行トリガー制限** | `cd.yml` は `main` への `push` と `workflow_dispatch` のみ許可 | `pull_request` / `pull_request_target` 経由の乗っ取りを遮断するため |
| **機密情報の隔離** | `RCON_PASSWORD` 等はホスト側 `.env`（`chmod 600`）へ初回自動生成 | パスワードや環境変数を Git や Actions の公開ログに出さないため |

---

<details><summary>補足・ローカル開発コマンドと運用仕様（クリックで展開）</summary>

### ローカル検証コマンド

```bash
# 静的解析 (ktlint)・単体テスト・Shadow JAR 一括ビルド
./gradlew check shadowJar

# ktlint の自動フォーマット適用
./gradlew ktlintFormat
```

### サーバー運用ディレクトリの扱い

- `deploy-and-restart.sh` は Runner の作業領域（`_work`）ではなく、ホスト側の永続ディレクトリ（既定: `$HOME/ququla-world-runtime`）へワールドと設定を保存します。
- デプロイ時は `data/plugins/*.jar` と `data/plugins/.paper-remapped` のみを削除して新しい `.jar` を配置するため、各プラグインの設定フォルダやワールドデータは保持されます。
- ポート `25565` を使用する他コンテナが稼働中の場合は、デプロイ前に自動で停止してポート競合を防ぎます。
- ビルド時に生成されたプラグイン `.jar` が 0 件の場合はエラーで停止し、稼働中のプラグインを削除しません。

### ライセンス

本リポジトリは [MIT License](LICENSE) のもとで公開されています。

</details>
