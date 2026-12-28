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
| **言語・API** | Kotlin `2.5.0` / Paper API `26.3` | Purpur 上位互換の `paper-api` を使い、サーバー互換性を保ちます |
| **サーバー本体** | Docker (`itzg/minecraft-server:java25` / `PURPUR`) | コンテナ起動時に `plugins/*.jar` のみを更新し、ワールドと設定を残します |
| **デプロイ基盤** | GitHub Actions (`ci.yml` / `cd.yml`) | クラウドビルドと Self-hosted Runner への自動反映を担います |

---

## 2. 収録プラグイン一覧

各プラグインの仕様・コマンド・設定詳細は、それぞれの `README.md` を参照してください。

| プラグイン | 役割 | 主なコマンド | 依存 | 詳細 |
| :--- | :--- | :--- | :--- | :--- |
| **WorldCore** | 王国納品・経済・実績・プロフィール管理の基盤 | `/deliv`, `/pf` | なし | [world-core/README.md](plugins/world-core/README.md) |
| **WorldFisher** | バイオーム別カスタム釣り・珍品判定・釣果図鑑 | `/fish` (`/wf`) | `WorldCore` | [world-fisher/README.md](plugins/world-fisher/README.md) |
| **WorldCarrier** | 中立・友好 MOB のヘッド捕獲運搬と生体納品 | `/carrier` (`/wc`) | `WorldCore` | [world-carrier/README.md](plugins/world-carrier/README.md) |
| **WorldMeat** | 樽×焚き火による燻製肉・香り×旨味ランク・図鑑 | `/meat` (`/wm`) | `WorldCore` | [world-meat/README.md](plugins/world-meat/README.md) |
| **WorldMDCH** | 一括破壊（鉱石/粘土/原木・葉/瓜類）・広範囲作物操作（収穫/種植え/骨粉） | `/mdch` (`/vein`) | `WorldCore` | [world-mdch/README.md](plugins/world-mdch/README.md) |
| **WorldWorkaholic** | 王国納品図鑑統合・パイオニア開拓任務・達成ボーナス | `/workaholic` (`/ww`) | `WorldCore` | [world-workaholic/README.md](plugins/world-workaholic/README.md) |
| **WorldBeer** | 蒸留台カスタムGUI・3パラメータ調合・追い足し造酒図鑑 | `/beer` (`/wb`) | `WorldCore` | [world-beer/README.md](plugins/world-beer/README.md) |
| **WorldStew** | 大釜×焚き火GUI・レシピ発見型シチュー・図鑑 | `/stew` (`/ws`) | `WorldCore` | [world-stew/README.md](plugins/world-stew/README.md) |
| **WorldSeed** | ふるい選別機GUI・厳選の種コレクション・骨粉還元 | `/seed` (`/wseed`) | `WorldCore` | [world-seed/README.md](plugins/world-seed/README.md) |

---

## 3. ディレクトリ構成

`plugins/` 配下を `settings.gradle.kts` が自動走査するため、ルート設定を書き換えずにプラグインを増やせます。

```text
ququla-world/
├── .github/workflows/
│   ├── ci.yml                 # PR・push時のクラウド検証 (ubuntu-latest固定)
│   └── cd.yml                 # 毎日 04:00 JST 定期・手動実行時のビルドと配備 (self-hosted)
├── gradle/
│   └── libs.versions.toml     # Kotlin / Paper API / Shadow / ktlint のバージョン管理
├── plugins/
│   ├── world-core/            # 基盤・王国納品・経済・実績プラグイン
│   ├── world-fisher/          # カスタム釣り・珍品判定プラグイン
│   ├── world-carrier/         # MOBヘッド捕獲運搬・生体納品プラグイン
│   ├── world-meat/            # 樽×焚き火の燻製肉プラグイン
│   ├── world-mdch/            # 一括破壊・広範囲作物一括操作プラグイン
│   ├── world-workaholic/      # 王国納品図鑑統合・パイオニア開拓任務プラグイン
│   ├── world-beer/            # 蒸留台カスタムGUI・3パラメータ造酒プラグイン
│   ├── world-stew/            # 大釜×焚き火GUI・レシピ発見型シチュープラグイン
│   └── world-seed/            # ふるい選別機GUI・厳選の種コレクションプラグイン
├── server/
│   ├── compose.yaml           # Purpur 26.3 サーバー定義 (port 25565)
│   └── scripts/
│       └── deploy-and-restart.sh  # 競合停止・JAR入替・コンテナ再起動スクリプト
├── build.gradle.kts           # プラグイン共通ビルド設定 (Java 25 / ShadowJar / ktlint)
└── settings.gradle.kts        # plugins/* 自動認識設定
```

---

## 4. 新規プラグインの追加手順

1. `plugins/<kebab-case-name>/` ディレクトリを作成し、`build.gradle.kts`（固有依存のみ）を配置します。
2. `src/main/resources/paper-plugin.yml` と `src/main/kotlin/...` にプラグイン本体を実装します。
3. `plugins/<kebab-case-name>/README.md` を作成し、本 README の「2. 収録プラグイン一覧」と「3. ディレクトリ構成」へ追記します。
4. `./gradlew check shadowJar` でフォーマット・テスト・`.jar` 生成を確認し、`main` へマージします。

---

## 5. Public 運用におけるセキュリティ設計

Self-hosted Runner を自宅サーバーに接続したままリポジトリを Public 公開するため、外部 PR による任意コード実行を防ぐ境界を設けています。

| 境界・対策 | 設定内容 | 目的 |
| :--- | :--- | :--- |
| **Runner の分離** | `ci.yml` は `ubuntu-latest` 固定、`cd.yml` の `deploy` のみ `self-hosted` | Fork PR の検証コードを自宅サーバーで絶対に実行させないため |
| **実行トリガー制限** | `cd.yml` は `schedule`（毎日 04:00 JST / 19:00 UTC）と `workflow_dispatch` のみ許可 | `pull_request` / `pull_request_target` 経由の乗っ取りを遮断しつつ、日中の連続マージでの再起動を防ぐため |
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
- コンテナが稼働中の場合は、停止前に RCON（`rcon-cli`）でゲーム内チャットへ再起動予告（既定 60 秒前: `あと1分でサーバーを再起動します。`）を送信してから再起動します（手動実行時は `notify_seconds: "0"` で即時再起動可能）。
- ビルド時に生成されたプラグイン `.jar` が 0 件の場合はエラーで停止し、稼働中のプラグインを削除しません。

### ライセンス

本リポジトリは [MIT License](LICENSE) のもとで公開されています。

</details>
