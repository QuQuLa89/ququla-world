# WorldCore

`ququla-world` 全プラグインの基盤となる、王国納品・経済・実績・プロフィール管理プラグインです。
王国納品用チェストによる遅延決済と、他プラグインが鑑定ロジック・実績・GUI ショートカットを登録できる共通 API（`WorldCoreApi`）を提供します。
他プラグイン（`WorldFisher`・`WorldCarrier`・`WorldMeat`・`WorldMDCH`・`WorldWorkaholic`・`WorldBeer`・`WorldStew`・`WorldSeed`）は `WorldCore` に依存します。

---

## 主な機能

1. 手持ちの通常チェストとコンパスを `/deliv` で「王国納品用チェスト」に変換します（少ない方の数だけ一括変換し、コンパスを消費します）。
2. 王国納品用チェストに納品対象アイテムを入れて閉じると回収され、ゲーム内 1〜4 日（既定 `1200〜4800` 秒）後にゴールド（G）として反映されます。
3. `/pf` の GUI で、残高・決済待ち件数・王国納品図鑑・実績一覧・他プラグインのコレクションへのショートカット、さらに「王国の爵位」「王室勲章」「王国への寄付」を利用できます（`WorldWorkaholic` 導入時は王国納品図鑑が統合版へ自動委譲されます）。
4. 死亡時の復活手数料（既定で所持ゴールドの `10%`）を徴収します。爵位に応じて最大 `3.0%` の控えめな割引が適用されます。
5. 爵位や購入した勲章の記号はチャットおよび TAB リストに表示され、王国への寄付が目標額へ達すると「王国大感謝祭」（納品報酬 `+10%`）が発動します。

---

## コマンド・権限

| コマンド | エイリアス | 説明 |
| :--- | :--- | :--- |
| `/deliverychest` | `/deliv` | 通常チェストとコンパスを王国納品用チェストに変換します |
| `/profile` | `/pf` | プロフィール・納品対象・実績・爵位・勲章・寄付の GUI を開きます |
| `/profile text` | `/pf text` | プロフィール情報をチャットへテキスト表示します |
| `/profile rank` | `/pf rank` | 王国の爵位画面を開きます |
| `/profile medal` | `/pf medal` | 王室勲章画面を開きます |
| `/profile donate` | `/pf donate` | 王国への寄付画面を開きます |

| 権限 | 既定 | 説明 |
| :--- | :--- | :--- |
| `worldcore.admin` | `op` | 王国納品チェストの保護バイパスなど管理者向け権限です |

---

## 依存関係・生成ファイル

| 項目 | 内容 |
| :--- | :--- |
| **必須依存** | なし（本プラグインが最基盤です） |
| **ランタイム提供** | `kotlin-stdlib` および `WorldCoreApi` サービス |
| **設定ファイル** | `plugins/WorldCore/config.yml` |
| **データベース** | `plugins/WorldCore/worldcore.db`（SQLite） |

---

<details><summary>補足・既定納品対象と実績一覧（クリックで展開）</summary>

### 既定の納品設定（`config.yml`）

- `delivery.min-delay-seconds`: `1200`（ゲーム内約 1 日）
- `delivery.max-delay-seconds`: `4800`（ゲーム内約 4 日）
- `delivery.check-interval-seconds`: `10`
- `revive.fee-rate`: `0.10`

| アイテム | ゴールド (G) | アイテム | ゴールド (G) |
| :--- | ---: | :--- | ---: |
| `COBBLESTONE` | 1 | `SPRUCE_LOG` / `BIRCH_LOG` | 3 |
| `WHEAT` / `CARROT` / `POTATO` / `STONE` | 2 | `COAL` | 4 |
| `OAK_LOG` | 3 | `BREAD` | 6 |
| `IRON_INGOT` | 10 | `GOLD_INGOT` | 15 |
| `DIAMOND` | 50 | | |

### 組み込み実績

| 実績名 | 解除条件 |
| :--- | :--- |
| 初納品 | 初めて王国にアイテムを納品する |
| 石材運搬人 | 丸石を累計 64 個以上納品する |
| 王国の働き手 | 累計 100 個以上のアイテムを納品する |

### モノレポ上のパッケージング規約

- 下流プラグインの `kotlin-stdlib` 重複同梱による `LinkageError` を防ぐため、`kotlin-stdlib` は `WorldCore` 側でのみ同梱しています。
- 関連: [ルート README](../../README.md)

</details>
