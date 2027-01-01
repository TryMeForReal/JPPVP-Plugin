# JPPVP

JPPVP公式プラグインです。

## 動作環境

- Minecraft / Paper 1.21.11
- Java 21

## ビルド方法

プロジェクトのディレクトリで以下のコマンドを実行してください。

```bash
gradle build
```

ビルドされたプラグインのJARファイルは `build/libs/` に生成されます。

## コマンド

| コマンド | 説明 | 権限 |
|---|---|---|
| `/jppvp` | プラグイン情報を表示します | `jppvp.admin` |
| `/jppvp reload` | プラグインの設定を再読み込みします | `jppvp.admin` |
| `/setspawn` | 現在地をスポーン地点に設定します | `jppvp.admin` |
| `/spawn` | 設定されたスポーン地点へ移動します | なし |
| `/hub` | スポーン地点と同じ場所へ移動します | なし |
| `/gmsp` | ゲームモードをスペクテイターに変更します（2回目で元のモードに戻ります） | `jppvp.helper` |
| `/gmsr` | ゲームモードをサバイバルに変更します（2回目で元のモードに戻ります） | `jppvp.helper` |
| `/gmad` | ゲームモードをアドベンチャーに変更します（2回目で元のモードに戻ります） | `jppvp.helper` |
| `/gmcr` | ゲームモードをクリエイティブに変更します（2回目で元のモードに戻ります） | `jppvp.helper` |
| `/offend <player> <offense|reason> <time|perm>` | 定型理由または自由入力の理由で一時BAN・永久BANします | `jppvp.admin` |
| `/unoffend` | BANを解除します | `jppvp.admin` |
| `/checkban` | BAN情報を確認します | `jppvp.helper` |
| `/serverstatus` | サーバーの稼働時間・Paper情報・Java情報・プレイヤー一覧・TPS・MSPT・CPU・メモリ・ワールド別チャンク数やエンティティ数などを表示します | `jppvp.helper` |
| `/duel <player> [kit] [first-to]` | プレイヤーに1対1のDuelを申請します | なし |
| `/accept` | Duel申請を承認します | なし |
| `/leave` | Duelから退出・棄権します | なし |
| `/arena <kit> <name> <pos1|pos2|spawn1|spawn2|save>` | Arenaの領域・スポーン地点を設定します | `jppvp.admin` |
| `/arena remove <kit> <name>` | 指定Arenaと保存データを削除します | `jppvp.admin` |
| `/arena list` | 登録済みArenaを表示します | `jppvp.admin` |
| `/kit list` | 使用可能なKitを表示します | なし |
| `/kit edit <kit>` | 自分のKitレイアウトをGUIで編集・保存します | なし |
| `/kit reset <kit>` | 自分のKitレイアウトを初期状態に戻します | なし |
| `/kit admin kitroom` | Vanilla Kitの管理用Kitroomを開きます | `jppvp.admin` |
| `/kit admin kitroom save` | Kitroomまたはカテゴリの編集内容を保存します | `jppvp.admin` |
| `/kit admin kitroom category remove <name>` | カテゴリと登録アイテムを削除します | `jppvp.admin` |

## 設定ファイル

コマンドごとの設定は、以下のディレクトリに保存されます。

`plugins/JPPVP/config/command/`

- `setspawn.yml`：`/setspawn` のメッセージ設定
- `spawn.yml`：`/spawn` と `/hub` のメッセージ設定
- `gmsp.yml`：`/gmsp` のメッセージ設定
- `gmsr.yml`：`/gmsr` のメッセージ設定
- `gmad.yml`：`/gmad` のメッセージ設定
- `gmcr.yml`：`/gmcr` のメッセージ設定
- `offend.yml`：BANコマンド、53種類の定型BAN理由、BAN画面、アニメーションの設定
- `kits.yml`：サーバー標準Kitのアイテム・防具・エンチャント設定
- `arenas.yml`：Duel Arenaのスポーン地点（自動生成）
- `arena-snapshots/`：Arenaのブロック状態（自動生成）
- `kitroom.yml`：Vanilla Admin Kitroomのカテゴリとアイテム（自動生成）
- `config.yml`：共通設定、Spear Swap Fixer、Pearl / Wind Charge設定
- `data/player-kits.yml`：プレイヤーごとのKit編集内容（自動生成）
- `data/player-state.yml`：対戦中のプレイヤー状態の復元データ（自動生成）
- `serverstatus.yml`：`/serverstatus` の表示設定

## 権限

JPPVPでは、以下の権限階層を採用しています。上位の権限は、その下位にあるすべての権限を継承します。

```text
jppvp.owner
└─ jppvp.admin
   └─ jppvp.mod
      └─ jppvp.helper
         └─ jppvp.media
            └─ jppvp.plus
               └─ jppvp.default
```

### BAN理由の指定

`/offend` の理由には、旧JPPVP 1.0から移植した53種類の理由IDを指定できます。

例：

```text
/offend Steve hacking 7d
/offend Alex advertising 30d
/offend Steve "Using an unauthorized client" perm
```

定型理由IDを指定すると、対応する英語の理由文がBAN情報に保存され、BAN画面と `/checkban` に表示されます。定型理由以外の文字列を指定した場合は、その文字列を自由入力の理由として扱います。理由IDは `plugins/JPPVP/config/command/offend.yml` の `offenses` から確認・編集できます。

## Duel / Arena / Kit

### Duel

```text
/duel <player> [kit] [first-to]
/accept
/leave
```

対戦申請は30秒で失効します。Kitは省略すると `sword` です。first-toは1〜5を指定できます。省略時はKitごとの既定値（Pot/NethOPは3、Maceは1、その他は2）を使用します。対戦開始時はAction Barに5秒カウントダウンを表示し、その後に `⚔ FIGHT ⚔` を表示します。Queueの先着プレイヤーとDuel申請者がBlue、相手がRedです。対戦中のスコア・プレイヤー名はチームカラーを使用します。対戦開始時にインベントリなどを保存し、終了・棄権・切断時に元の状態へ戻します。サーバー再起動後の再ログイン時にも保存済み状態の復元を試みます。

### Arena

```text
/arena <kit> <name> spawn1
/arena <kit> <name> spawn2
/arena <kit> <name> pos1
/arena <kit> <name> pos2
/arena <kit> <name> save
/arena remove <kit> <name>
/arena list
```

spawn1 / spawn2はプレイヤーの開始地点、pos1 / pos2はアリーナ領域の対角線上の角です。saveで領域のブロック状態を保存し、Duel終了後に復元します。removeは指定したKitのArenaと保存データだけを削除します。Arenaは対戦中にロックされ、同じArenaが同時に複数のDuelに使われることを防ぎます。

### Kit Editor

```text
/kit list
/kit edit sword
/kit reset sword
```

GUIのSaveで個人レイアウトを保存します。Cancelは変更を破棄し、Resetはサーバー標準Kitに戻します。標準Kitの内容は `kits.yml` で編集できます。

### Vanilla Admin Kitroom

```text
/kit admin kitroom
/kit admin kitroom save
/kit admin kitroom category remove <name>
```

Admin KitroomはVanilla Kit専用の管理GUIです。カテゴリ用アイテムの表示名に `#CategoryName` を含めて配置し、saveでカテゴリを登録します。登録済みカテゴリをクリックすると、そのカテゴリのアイテム編集画面が開きます。カテゴリ画面でアイテムを編集した後もsaveで保存します。category removeはカテゴリと登録済みアイテムをまとめて削除し、メイン画面を更新します。

## 投射物設定

Ender PearlとWind Chargeの設定はKit共通で、`plugins/JPPVP/config.yml` の `projectiles` から管理します。初期値はバニラ挙動を変えない中立値です。設定変更後は `/jppvp reload` で反映できます。これらの初期値はmcpvp.clubの非公開設定を示すものではありません。

```yaml
projectiles:
  pearl:
    enabled: true
    speed-multiplier: 1.0
    y-boost: 0.0
    anti-gravity: 0.0
  wind-charge:
    enabled: true
    speed-multiplier: 1.0
    y-boost: 0.0
    anti-gravity: 0.0
```

Spear swap fixerも同じ `config.yml` で管理します。外部プラグインへの依存はありません。
