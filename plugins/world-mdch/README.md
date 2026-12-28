# WorldMDCH

鉱石・粘土・原木・カボチャ/スイカの一括破壊（MineAll / DigAll / CutAll）と、広範囲の作物一括操作（自動収穫＋種植え直し / 一斉種植え / 一斉骨粉連打）を行うプラグインです。
すべての機能は **スニーク中（`SURVIVAL` モード限定）** のみ発動するため、通常の建築・整地中の誤爆を抑えられます。
実績連携のため、基盤プラグイン [WorldCore](../world-core/README.md) が必須です。

---

## 主な機能

1. **MineAll（鉱石）**: ツルハシで鉱石をスニーク破壊すると、26近傍の同鉱脈（通常・深層岩混在可）を上限 `64` ブロックまで連鎖破壊します（`isPreferredTool` 判定により採掘レベル不足の消滅を防止）。
2. **DigAll（粘土・砂利等）**: シャベルで対象ブロックをスニーク破壊すると、6近傍を上限 `64` ブロックまで上から下へ連鎖破壊します。
3. **CutAll（原木・自然葉）**: 斧で原木をスニーク破壊すると、同高度・上方向（26近傍 `dy >= 0`）を上限 `128` 本まで伐採し、周囲の **自然葉のみ**（`isPersistent == false`）を耐久消費なしで自動除去します。
4. **カボチャ・スイカ一括破壊**: 斧で `PUMPKIN` / `MELON` をスニーク破壊すると、26近傍を上限 `64` 個まで連鎖破壊します。
5. **広範囲作物一括操作（`crop` モード）**: 周囲 **11×11（段差 ±1）** の範囲で以下の3操作を行います。
   - **自動収穫**: 成熟作物へスニーク＋右クリックすると種類問わずまとめて収穫し、ドロップ品（無ければインベントリの通常種）から 1 個消費して植え直します。
   - **一斉種植え**: 通常の種を持って対応土壌（`FARMLAND` / ネザーウォートは `SOUL_SAND`）かつ上が空気のマスへスニーク＋右クリックすると、メインハンド→ストレージの順に種を消費してクリック地点から近い順に一斉に植えます。
   - **一斉骨粉使用**: 通常の骨粉を持って未成熟な骨粉対応作物（`NETHER_WART` を除く）へスニーク＋右クリックすると、メインハンド→ストレージの順に骨粉を消費して範囲内の未成熟作物を最大成熟まで連打成長させます（1マスあたり安全上限 16 回）。

---

## コマンド・権限

| コマンド | エイリアス | 説明 |
| :--- | :--- | :--- |
| `/mdch` / `/mdch status` | `/vein` | 5モードの ON/OFF 状態と累計統計を表示します |
| `/mdch toggle` | `/vein toggle` | 全モードを一括切替します（1つでも ON なら全 OFF） |
| `/mdch on` / `/mdch off` | `/vein on` / `off` | 全モードを一括で ON / OFF にします |
| `/mdch <mine\|dig\|cut\|melon\|crop> [on\|off]` | `/vein <mode> ...` | 指定モードを個別トグルまたは ON / OFF 指定します |

特別な権限は不要です。

---

## 依存関係・生成ファイル

| 項目 | 内容 |
| :--- | :--- |
| **必須依存** | `WorldCore`（`load: BEFORE` / `required: true`） |
| **設定ファイル** | `plugins/WorldMDCH/config.yml` |
| **データベース** | `plugins/WorldMDCH/worldmdch.db`（SQLite WAL） |

---

<details><summary>補足・安全設計・既定対象ブロック・実績（クリックで展開）</summary>

### 安全設計

- ツール耐久保護（`durability.preserve-tool: true`）: 追加の連鎖破壊を残り耐久 `1` で停止します（元ブロック自身の破壊はバニラ仕様のままです）。
- ネザー幹のワートブロック除去（`cut.break-nether-warts: true`）は半径 `3` 以内が対象です。ワートブロックには自然/設置フラグがないため、建築物で使う場合はスニークを外すか `/mdch cut off` を推奨します。
- 種がドロップにもインベントリにも無い場合、植え直さず空気ブロックとして無限増殖を防ぎます。
- 種・骨粉のインベントリ消費は `persistentDataContainer.isEmpty` を確認し、カスタムアイテムの誤消費を防ぎます。

### 既定対象ブロック（`config.yml`）

- **MineAll（19種）**: `COAL_ORE` / `COPPER_ORE` / `IRON_ORE` / `GOLD_ORE` / `REDSTONE_ORE` / `LAPIS_ORE` / `DIAMOND_ORE` / `EMERALD_ORE` 各通常＋`DEEPSLATE_*`、`NETHER_GOLD_ORE`、`NETHER_QUARTZ_ORE`、`ANCIENT_DEBRIS`
- **DigAll（9種）**: `CLAY`, `GRAVEL`, `SAND`, `RED_SAND`, `SOUL_SAND`, `SOUL_SOIL`, `SNOW_BLOCK`, `MUD`, `MYCELIUM`（誤爆防止のため土・草ブロックは既定除外）
- **CutAll（12種）**: `OAK_LOG`, `SPRUCE_LOG`, `BIRCH_LOG`, `JUNGLE_LOG`, `ACACIA_LOG`, `DARK_OAK_LOG`, `MANGROVE_LOG`, `CHERRY_LOG`, `PALE_OAK_LOG`, `POPLAR_LOG`（葉は `ORANGE`/`RED`/`YELLOW_POPLAR_LEAVES` 対応）, `CRIMSON_STEM`, `WARPED_STEM`
- **カボチャ・スイカ（2種）**: `PUMPKIN`, `MELON`（`CARVED_PUMPKIN` は除外）
- **作物一括操作（5種）**: `WHEAT`, `CARROTS`, `POTATOES`, `BEETROOTS`, `NETHER_WART`（骨粉対象は `NETHER_WART` 以外の4種）

### 登録実績

| 実績名 | 解除条件 |
| :--- | :--- |
| 一括破壊デビュー | 初めて一括破壊（MineAll・DigAll・CutAll・カボチャ/スイカ）を発動する |
| 鉱脈の採掘者 | MineAll で鉱石を累計 100 ブロック一括破壊する |
| 森の伐採者 | CutAll で原木を累計 100 ブロック一括破壊する |
| 大農園の収穫者 | 作物の自動収穫で累計 100 マス収穫する |

- 関連: [ルート README](../../README.md) / [WorldCore](../world-core/README.md)

</details>
