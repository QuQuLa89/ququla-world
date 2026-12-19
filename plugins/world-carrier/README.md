# WorldCarrier

中立・友好 MOB をヘッドアイテムとして捕獲し、好きな場所へ再召喚したり王国へ生体納品したりできるプラグインです。
Paper `26.3` の `EntitySnapshot` を SQLite に保存するため、MOB の個性を保ったまま持ち運べます。
利用には基盤プラグイン [WorldCore](../world-core/README.md) が必須です。

---

## 主な機能

1. **捕獲**: 両手を空にした状態で「スニーク＋右クリック」すると、対象 MOB を専用ヘッドアイテムに格納します（頭装備は禁止されています）。
2. **再召喚**: 格納ヘッドを地面に設置すると、元の位置へ即座に MOB を再召喚します（頭上スペース確認・原子的な状態更新で複製や消失を防ぎます）。
3. **王国生体納品**: 格納ヘッドを王国納品用チェストに入れるとポイントで買い取られ、コレクション（`/carrier`）へ記録されます。
4. **MOB 別カスタムヘッド**: カタログ 30 種すべてに専用テクスチャ（`textures.minecraft.net` Base64）を組み込んでおり、見た目で判別できます。

---

## コマンド・権限

| コマンド | エイリアス | 説明 |
| :--- | :--- | :--- |
| `/carrier` | `/wc` | MOB 納品コレクション GUI を開きます |
| `/carrier text` | `/wc text` | MOB 納品コレクションをチャットへテキスト表示します |

| 権限 | 既定 | 説明 |
| :--- | :--- | :--- |
| `worldcarrier.admin` | `op` | 他プレイヤーの懐き MOB も運搬可能にする管理者権限です |

---

## 依存関係・生成ファイル

| 項目 | 内容 |
| :--- | :--- |
| **必須依存** | `WorldCore`（`load: BEFORE` / `required: true`） |
| **設定ファイル** | `plugins/WorldCarrier/config.yml` |
| **データベース** | `plugins/WorldCarrier/worldcarrier.db`（SQLite WAL） |

---

<details><summary>補足・捕獲制限とカタログ30種・実績（クリックで展開）</summary>

### 捕獲制限・保護

- 既定では敵対 MOB（Enemy）・ボス・プレイヤー・非 MOB 以外は捕獲可能です。
- `capture.deny-types`（既定: `ENDER_DRAGON`, `WITHER`, `WARDEN`, `ELDER_GUARDIAN`）は `allow-types` より優先して拒否されます。
- 他プレイヤーの懐き MOB や懐きキツネは、`worldcarrier.admin` 権限がないと捕獲できません。

### カタログ 30 種と納品ポイント（未登録種は既定 `15 pt`）

| MOB | pt | MOB | pt | MOB | pt |
| :--- | ---: | :--- | ---: | :--- | ---: |
| 村人 (`VILLAGER`) | 150 | パンダ (`PANDA`) | 65 | ラマ (`LLAMA`) | 35 |
| スニッファー (`SNIFFER`) | 90 | ウーパールーパー (`AXOLOTL`) | 60 | オオカミ (`WOLF`) | 35 |
| アレイ (`ALLAY`) | 85 | シロクマ (`POLAR_BEAR`) | 60 | ネコ (`CAT`) | 35 |
| ムーシュルーム (`MOOSHROOM`) | 80 | ラバ (`MULE`) | 45 | キツネ (`FOX`) | 35 |
| アイアンゴーレム (`IRON_GOLEM`) | 75 | オウム (`PARROT`) | 45 | ヤギ (`GOAT`) | 35 |
| ウマ (`HORSE`) | 40 | ラクダ (`CAMEL`) | 45 | カメ (`TURTLE`) | 35 |
| ロバ (`DONKEY`) | 40 | ストライダー (`STRIDER`) | 45 | アルマジロ (`ARMADILLO`) | 35 |
| ミツバチ (`BEE`) | 30 | イルカ (`DOLPHIN`) | 45 | ウシ (`COW`) | 20 |
| カエル (`FROG`) | 30 | ウサギ (`RABBIT`) | 20 | ブタ (`PIG`) | 18 |
| スノーゴーレム (`SNOW_GOLEM`) | 30 | ヒツジ (`SHEEP`) | 18 | ニワトリ (`CHICKEN`) | 15 |

### テクスチャ設定（`config.yml`）

- `texture` には Base64 文字列または `textures.minecraft.net` URL を指定できます。
- 省略時は組み込みデフォルトテクスチャが適用され、`"none"` を指定すると標準プレイヤーヘッドになります。

### 登録実績

| 実績名 | 解除条件 |
| :--- | :--- |
| 初めての生体納品 | 初めて MOB を王国に納品する |
| 王国への人材紹介 | 村人を王国に納品する |
| 生体収集家 | 5 種類以上の MOB を王国に納品する |
| 王国の博物学者 | 10 種類以上の MOB を王国に納品する |

- 関連: [ルート README](../../README.md) / [WorldCore](../world-core/README.md)

</details>
