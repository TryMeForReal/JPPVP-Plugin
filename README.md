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
